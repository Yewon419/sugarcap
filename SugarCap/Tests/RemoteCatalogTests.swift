import CryptoKit
import XCTest

@testable import SugarCap

/// 원격 카탈로그(SPEC §2.3). 목 없이 실제 번들 카탈로그와 실제 raw 주소를 쓴다.
/// 캐시 폴더와 UserDefaults 키는 테스트마다 따로 둬 앱 설정을 건드리지 않는다.
/// 캐시 테스트는 테스트마다 만든 키로 서명하고, 실제 raw 조회는 앱에 넣은 공개키(`CatalogSignature`)로 확인한다.
final class RemoteCatalogTests: XCTestCase {
    private var bundle: Bundle { Bundle(for: Self.self) }
    private var remote: RemoteCatalog!
    private var signer: Curve25519.Signing.PrivateKey!
    private static let mainData = URL(string: "https://raw.githubusercontent.com/Yewon419/sugarcap/main/data/")!
    private static let repoData = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .appendingPathComponent("data", isDirectory: true)

    override func setUpWithError() throws {
        signer = Curve25519.Signing.PrivateKey()
        remote = makeRemote(publicKey: signer.publicKey.rawRepresentation)
    }

    private func makeRemote(publicKey: Data) -> RemoteCatalog {
        let id = UUID().uuidString
        return RemoteCatalog(
            baseURL: Self.mainData,
            cacheDirectory: FileManager.default.temporaryDirectory.appendingPathComponent("RemoteCatalogTests-\(id)"),
            keyPrefix: "remoteCatalogTests.\(id)",
            publicKey: publicKey
        )
    }

    override func tearDownWithError() throws {
        for country in MenuCountry.allCases {
            UserDefaults.standard.removeObject(forKey: "\(remote.keyPrefix).\(country.rawValue)")
        }
        if FileManager.default.fileExists(atPath: remote.cacheDirectory.path) {
            try FileManager.default.removeItem(at: remote.cacheDirectory)
        }
    }

    /// 앞부분만 읽은 `built_at`이 통째로 디코딩한 값과 같아야 번들·캐시 비교가 맞는다.
    func testBundledBuiltAtMatchesFullDecode() throws {
        for country in MenuCountry.allCases {
            let full = try CatalogStore.loadBundled(country, from: bundle)
            XCTAssertEqual(try CatalogStore.bundledBuiltAt(country, from: bundle), full.builtAt, country.rawValue)
        }
    }

    func testNewerCacheWinsAndStaleCacheIsDropped() throws {
        let bundled = try CatalogStore.bundledBuiltAt(.tw, from: bundle)
        let later = "2099-01-01T00:00:00+00:00"
        try writeCache(.tw, builtAt: later)

        XCTAssertEqual(try remote.loadNewest(.tw, from: bundle).builtAt, later, "번들보다 새 캐시를 안 씀")

        try writeCache(.tw, builtAt: "2000-01-01T00:00:00+00:00")
        XCTAssertEqual(try remote.loadNewest(.tw, from: bundle).builtAt, bundled, "번들보다 오래된 캐시를 씀")
        XCTAssertFalse(FileManager.default.fileExists(atPath: remote.cacheURL(.tw).path), "따라잡힌 캐시가 남음")
        XCTAssertEqual(remote.record(.tw)?.saved, false)
    }

    func testBrokenCacheFallsBackToBundleAndForgetsRecord() throws {
        let bundled = try CatalogStore.bundledBuiltAt(.tw, from: bundle)
        try FileManager.default.createDirectory(at: remote.cacheDirectory, withIntermediateDirectories: true)
        try Data("{\"schema_version\": 3".utf8).write(to: remote.cacheURL(.tw))
        try saveRecord(.tw, builtAt: "2099-01-01T00:00:00+00:00")

        XCTAssertEqual(try remote.loadNewest(.tw, from: bundle).builtAt, bundled)
        XCTAssertNil(remote.record(.tw), "깨진 캐시의 기록이 남아 ETag로 다시 받기를 막음")
        XCTAssertFalse(FileManager.default.fileExists(atPath: remote.cacheURL(.tw).path))
    }

    /// 서명을 보기 전 버전이 남긴 캐시(서명 파일 없음)는 쓰지 않고 기록째 지운다.
    func testCacheWithoutSignatureIsDropped() throws {
        let bundled = try CatalogStore.bundledBuiltAt(.tw, from: bundle)
        try writeCache(.tw, builtAt: "2099-01-01T00:00:00+00:00")
        try FileManager.default.removeItem(at: remote.signatureURL(.tw))

        XCTAssertEqual(try remote.loadNewest(.tw, from: bundle).builtAt, bundled, "서명 없는 캐시를 씀")
        XCTAssertNil(remote.record(.tw), "서명 없는 캐시의 기록이 남아 다시 받기를 막음")
        XCTAssertFalse(FileManager.default.fileExists(atPath: remote.cacheURL(.tw).path))
    }

    func testCacheSignedByAnotherKeyIsDropped() throws {
        let bundled = try CatalogStore.bundledBuiltAt(.tw, from: bundle)
        try writeCache(.tw, builtAt: "2099-01-01T00:00:00+00:00")
        let forged = try Curve25519.Signing.PrivateKey().signature(for: Data(contentsOf: remote.cacheURL(.tw)))
        try Data((forged.base64EncodedString() + "\n").utf8).write(to: remote.signatureURL(.tw))

        XCTAssertEqual(try remote.loadNewest(.tw, from: bundle).builtAt, bundled, "다른 키로 서명한 캐시를 씀")
        XCTAssertNil(remote.record(.tw))
        XCTAssertFalse(FileManager.default.fileExists(atPath: remote.signatureURL(.tw).path), "서명 파일이 남음")
    }

    /// 앱에 넣은 공개키가 리포 `data/catalog-signing.pub`(CI가 검증에 쓰는 키)과 같아야 한다.
    func testEmbeddedKeyMatchesRepoPublicKey() throws {
        let text = try String(contentsOf: Self.repoData.appendingPathComponent("catalog-signing.pub"), encoding: .utf8)
        XCTAssertEqual(Data(base64Encoded: text.trimmingCharacters(in: .whitespacesAndNewlines)), CatalogSignature.publicKey)
    }

    /// 파이프라인(Python `cryptography`)이 만든 리포 서명을 CryptoKit이 받아들이는지. 번들 카탈로그는 리포 `data/` 그대로다.
    func testBundledCatalogsVerifyWithRepoSignatures() throws {
        for country in MenuCountry.allCases {
            let url = try XCTUnwrap(bundle.url(forResource: country.catalogResourceName, withExtension: "json"))
            let signature = try Data(contentsOf: Self.repoData.appendingPathComponent(url.lastPathComponent + ".sig"))
            XCTAssertTrue(
                try CatalogSignature.isValid(signature, for: Data(contentsOf: url), publicKey: CatalogSignature.publicKey),
                country.rawValue)
        }
    }

    /// 실제 raw 조회를 다른 키로 확인하면 서명이 안 맞아 저장하지 않고, 새 ETag도 남기지 않는다.
    func testRefreshRejectsSignatureFromAnotherKey() async throws {
        do {
            _ = try await remote.refresh(.tw, from: bundle, now: Date())
            XCTFail("다른 키로 받은 카탈로그를 받아들임")
        } catch RemoteCatalogError.badSignature {
        } catch RemoteCatalogError.transport(let url, let underlying) {
            throw XCTSkip("raw 연결 실패로 건너뜀: \(url) \(underlying)")
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: remote.cacheURL(.tw).path), "서명이 안 맞는 파일을 저장함")
        XCTAssertEqual(remote.record(.tw)?.etag, "", "서명이 안 맞는 파일의 ETag를 남김")
        XCTAssertEqual(remote.record(.tw)?.saved, false)
    }

    /// 실제 raw 조회(앱에 넣은 공개키): 처음엔 받고, 6시간 뒤엔 ETag로 304, 그 사이엔 건너뛴다.
    /// 연결 실패만 건너뛴다(`UpdateCheckTests.testStoreLookupReturnsVersion`과 같은 이유). HTTP·형식·서명 오류는 실패다.
    func testRefreshDownloadsThenGetsNotModified() async throws {
        remote = makeRemote(publicKey: CatalogSignature.publicKey)
        let start = Date()
        let first: RemoteCatalogOutcome
        do {
            first = try await remote.refresh(.tw, from: bundle, now: start)
        } catch RemoteCatalogError.transport(let url, let underlying) {
            throw XCTSkip("raw 연결 실패로 건너뜀: \(url) \(underlying)")
        }
        switch first {
        case .saved, .notNewer: break
        default: XCTFail("첫 조회가 받지 않음: \(first)")
        }
        XCTAssertFalse(remote.record(.tw)?.etag.isEmpty ?? true, "ETag를 못 받음")

        let soon = try await remote.refresh(.tw, from: bundle, now: start.addingTimeInterval(3600))
        XCTAssertEqual(soon, .skipped)

        let later: RemoteCatalogOutcome
        do {
            later = try await remote.refresh(.tw, from: bundle, now: start.addingTimeInterval(7 * 3600))
        } catch RemoteCatalogError.transport(let url, let underlying) {
            throw XCTSkip("raw 연결 실패로 건너뜀: \(url) \(underlying)")
        }
        XCTAssertEqual(later, .notModified, "같은 파일을 다시 받음")
    }

    private func writeCache(_ country: MenuCountry, builtAt: String) throws {
        let url = try XCTUnwrap(bundle.url(forResource: country.catalogResourceName, withExtension: "json"))
        let text = try String(contentsOf: url, encoding: .utf8)
        let bumped = text.replacingOccurrences(
            of: #""built_at"\s*:\s*"[^"]+""#, with: "\"built_at\": \"\(builtAt)\"", options: .regularExpression)
        try FileManager.default.createDirectory(at: remote.cacheDirectory, withIntermediateDirectories: true)
        let data = Data(bumped.utf8)
        try data.write(to: remote.cacheURL(country))
        try Data((try signer.signature(for: data).base64EncodedString() + "\n").utf8).write(to: remote.signatureURL(country))
        try saveRecord(country, builtAt: builtAt)
    }

    private func saveRecord(_ country: MenuCountry, builtAt: String) throws {
        let record = RemoteCatalogRecord(etag: "test", builtAt: builtAt, saved: true, checkedAt: Date())
        UserDefaults.standard.set(try JSONEncoder().encode(record), forKey: "\(remote.keyPrefix).\(country.rawValue)")
    }
}
