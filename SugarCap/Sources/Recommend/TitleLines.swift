import Foundation

/// 한 줄에 안 들어가는 음료 이름을 띄어쓰기에서 두 줄로 나눈다. 두 줄 길이가 가장 비슷한 자리를 고른다
/// ("아이스 스타벅스 / 돌체 라떼"). 글자 단위로 접히면 "라 / 떼"처럼 끝 글자만 떨어진다(대표님 2026-12-30).
enum TitleLines {
    /// 나눌 자리가 없으면 nil.
    static func balanced(_ name: String) -> String? {
        let words = name.split(separator: " ").map(String.init)
        guard words.count > 1 else { return nil }
        var best: (text: String, width: Int)?
        for index in 1..<words.count {
            let first = words[..<index].joined(separator: " ")
            let second = words[index...].joined(separator: " ")
            // 괄호 안과 "+" 같은 기호 뒤에서는 끊지 않는다.
            if first.filter({ $0 == "(" }).count != first.filter({ $0 == ")" }).count { continue }
            if !words[index - 1].contains(where: { $0.isLetter || $0.isNumber }) { continue }
            let width = max(width(first), width(second))
            if let best, best.width < width { continue }
            best = ("\(first)\n\(second)", width)
        }
        return best?.text
    }

    /// 한글·한자는 영문·숫자의 두 배 폭으로 센다.
    private static func width(_ text: String) -> Int {
        text.unicodeScalars.reduce(0) { $0 + ($1.value >= 0x1100 ? 2 : 1) }
    }
}
