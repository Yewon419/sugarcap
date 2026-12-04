import AVFoundation
import OSLog
import SwiftData
import SwiftUI
import UIKit

@main
struct SugarCapApp: App {
    /// 고른 나라의 번들 카탈로그. 나라가 바뀔 때만 다시 읽는다(한국 약 8.3MB, 편의점이 대부분이다. 로드 시간은 `CatalogTests`가 잰다).
    @State private var catalog: LoadedCatalog
    /// App Group 컨테이너에 둔다(§4.6). 위젯이 같은 파일을 읽는다.
    private let container: ModelContainer

    init() {
        do {
            // 위젯은 `SharedStore.makeContainer`로 연다. 앱만 첫 실행에 옛 앱 전용 저장소를 옮긴다(`GroupMigration`).
            container = try ModelContainer(for: SharedStore.schema, configurations: GroupMigration.appConfiguration())
        } catch {
            Logger(subsystem: "com.sugarcap.app", category: "store")
                .fault("저장소를 열지 못함: \(String(describing: error), privacy: .public)")
            fatalError("SwiftData 저장소를 열 수 없습니다: \(error)")
        }

        // 첫 화면부터 맞는 나라를 그리도록 저장된 설정을 여기서 먼저 읽는다. 설정 행이 없으면(첫 실행) 기기 지역.
        let stored: AppSettings?
        do {
            stored = try container.mainContext.fetch(FetchDescriptor<AppSettings>()).first
        } catch {
            Logger(subsystem: "com.sugarcap.app", category: "store")
                .error("설정을 읽지 못해 기기 지역으로 메뉴 국가를 정함: \(String(describing: error), privacy: .public)")
            stored = nil
        }
        Self.moveFromGlobalOnce(stored, in: container.mainContext)
        let country = stored?.menuCountry ?? MenuCountry.resolve(storedCode: nil, region: Locale.current.region)
        _catalog = State(initialValue: LoadedCatalog(country: country))

        // 컵 스킨 안내가 설정·보관함 단계에서 앱이 꺼졌으면 단계가 남아 체험 권유·위젯 안내·이용 기록 동의를 막는다.
        // 시작할 때는 설정 시트가 없으니 0으로 되돌린다(대표님 2026-12-04).
        UserDefaults.standard.set(0, forKey: CupSkinGuide.stageKey)

        // 고른 잔이 가진 잔이 아니면 기본 잔으로 그린다(§4.10). 거래 행을 못 읽으면 선택을 건드리지 않는다.
        CupSetChoice.moveToSharedStore(bundleID: Bundle.main.bundleIdentifier ?? "com.sugarcap.app")
        do {
            let trades = try container.mainContext.fetch(FetchDescriptor<TradeOffer>())
            let gifts = try container.mainContext.fetch(FetchDescriptor<GiftEvent>())
            CupSetChoice.dropUnowned(
                owned: TradeMath.ownedSets(trades: trades.map(\.record)).union(GiftContent.wonSets(in: gifts))
            )
        } catch {
            Logger(subsystem: "com.sugarcap.app", category: "store")
                .error("거래 기록을 읽지 못해 고른 잔을 그대로 둠: \(String(describing: error), privacy: .public)")
        }

        // 기본 카테고리 .soloAmbient는 소리 없는 컵 대기 루프(AVPlayer)만 돌아도 다른 앱 음악을 끊는다. 소리를 내지 않는 앱이라 섞어 둔다.
        do {
            try AVAudioSession.sharedInstance().setCategory(.ambient)
        } catch {
            Logger(subsystem: "com.sugarcap.app", category: "audio")
                .error("오디오 세션을 ambient로 못 바꿈: \(String(describing: error), privacy: .public)")
        }

        if SharedStore.groupContainerURL == nil {
            // 실기기에서 이 로그가 보이면 entitlement가 빠진 빌드다. 위젯이 기록을 못 읽는다.
            Logger(subsystem: "com.sugarcap.app", category: "store")
                .error("App Group이 없어 앱 전용 저장소를 쓴다(위젯은 빈 값으로 보인다).")
        }
    }

    /// 영국·아일랜드·캐나다·호주 사용자가 나라가 생기기 전 빌드에서 저장한 `global`을 그 나라로 한 번만 옮긴다(SPEC §9.9, 대표님 2026-11-29).
    /// 새로 설치한 앱(설정 행 없음)은 옮길 것 없이 끝낸다. 그래야 온보딩에서 `global`을 직접 고른 사용자가 다음 실행에 바뀌지 않는다.
    /// 옮긴 뒤 사용자가 `global`을 다시 고르면 그대로 둔다. 저장에 실패하면 다음 실행에 다시 시도한다.
    private static func moveFromGlobalOnce(_ settings: AppSettings?, in context: ModelContext) {
        let doneKey = "menuCountryMovedFromGlobal"
        guard !UserDefaults.standard.bool(forKey: doneKey) else { return }
        if let settings, let moved = MenuCountry.movedFromGlobal(storedCode: settings.menuCountryCode, region: Locale.current.region) {
            settings.menuCountryCode = moved.rawValue
            do {
                try context.save()
            } catch {
                Logger(subsystem: "com.sugarcap.app", category: "store")
                    .error("메뉴 국가를 global에서 옮기지 못함: \(String(describing: error), privacy: .public)")
                return
            }
        }
        UserDefaults.standard.set(true, forKey: doneKey)
    }

    /// 세그먼트 컨트롤(`.pickerStyle(.segmented)`) 글자는 기본이 13pt 고정이라 큰 글자에서 혼자 작게 남는다.
    /// 같은 13pt를 footnote 비율로 키우되 24pt에서 멈춘다(세 칸짜리 "100 g"이 잘리지 않는 선). 실행 중에 글자 크기를 바꾸면 다음 실행부터 반영된다.
    /// `App.init`에서 부르면 에셋 액센트가 붙기 전에 UIKit이 먼저 떠 앱 전체가 시스템 파랑이 됐다(2026-09-26). 첫 화면이 뜬 뒤에 부른다.
    private static func scaleSegmentedControlTitles() {
        let metrics = UIFontMetrics(forTextStyle: .footnote)
        let appearance = UISegmentedControl.appearance()
        appearance.setTitleTextAttributes(
            [.font: metrics.scaledFont(for: .systemFont(ofSize: 13, weight: .regular), maximumPointSize: 24)], for: .normal
        )
        appearance.setTitleTextAttributes(
            [.font: metrics.scaledFont(for: .systemFont(ofSize: 13, weight: .semibold), maximumPointSize: 24)], for: .selected
        )
    }

    var body: some Scene {
        WindowGroup {
            RootView(catalog: catalog)
                // 액센트 정의는 에셋 `AccentColor` 하나(§5). 전역 설정이 어떤 이유로 안 붙어도 같은 색이 되게 루트에 한 번 더 건다.
                .tint(Color("AccentColor"))
                // 글꼴을 따로 주지 않은 글자는 Pretendard 본문(AppFont).
                .font(AppFont.pretendard(17, .regular))
                .onAppear(perform: Self.scaleSegmentedControlTitles)
        }
        .modelContainer(container)
    }
}
