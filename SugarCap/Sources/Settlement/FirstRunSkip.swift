import Foundation

/// 온보딩 영상·캐릭터 소개·첫 먹이기의 "건너뛰기"는 뺐다(대표님 2026-11-06). UI 테스트만 Debug `-uiTestSkip YES`로
/// 버튼을 다시 띄워 지나간다(영상·튜토리얼을 매번 끝까지 보면 CI가 수십 분 늘어난다). Release에서는 늘 없다.
enum FirstRunSkip {
    static var isAllowed: Bool {
        #if DEBUG
        return UserDefaults.standard.bool(forKey: "uiTestSkip")
        #else
        return false
        #endif
    }

    /// UI 테스트(`-videoHold YES`): 온보딩 영상·캐릭터 소개가 끝나도 마지막 장면에 멈춰 둔다. 느린 CI에서 누르는 사이
    /// 영상이 끝나 다음 화면으로 넘어가 버튼이 사라졌다(2026-12-01 main f5c92e9·c9c08b2). 누르면 그대로 넘어간다.
    static var holdsVideoEnd: Bool {
        #if DEBUG
        return UserDefaults.standard.bool(forKey: "videoHold")
        #else
        return false
        #endif
    }
}
