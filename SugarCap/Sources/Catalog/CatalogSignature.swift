import CryptoKit
import Foundation

/// 원격 카탈로그 서명(SPEC §2.3). 카탈로그마다 `<이름>.json.sig`(Ed25519 서명 64바이트 base64)가 있고,
/// 개인키는 리포 밖 로컬에만 있다(`tools/scrape`의 `sugarcap_scrape.sign`). 공개키는 리포 `data/catalog-signing.pub`과 같다.
enum CatalogSignature {
    static let publicKey = Data(base64Encoded: "GAt4Ida8OWKHUAyMckpDUdGot6dPgIF6uz8Mt4CYiW4=")!

    /// `signatureFile`은 `.sig` 파일 내용 그대로(base64 한 줄, 끝 줄바꿈 허용).
    static func isValid(_ signatureFile: Data, for data: Data, publicKey: Data) throws -> Bool {
        let key = try Curve25519.Signing.PublicKey(rawRepresentation: publicKey)
        let text = String(decoding: signatureFile, as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines)
        guard let signature = Data(base64Encoded: text) else { return false }
        return key.isValidSignature(signature, for: data)
    }
}
