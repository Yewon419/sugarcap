import Foundation

/// 잔 수. ½ → 1 → 2 … 99. 반 잔이면 `quantity`는 1이다(`Entry.halfCup`).
struct CupCount: Equatable, Hashable {
    private(set) var quantity: Int
    private(set) var isHalf: Bool

    init(quantity: Int = 1, isHalf: Bool = false) {
        self.quantity = isHalf ? 1 : min(max(quantity, 1), 99)
        self.isHalf = isHalf
    }

    /// 한 잔 값에 곱할 수. 반 잔이면 0.5.
    var cups: Double { isHalf ? 0.5 : Double(quantity) }

    var canStepDown: Bool { !isHalf }
    var canStepUp: Bool { quantity < 99 }

    mutating func stepDown() {
        if quantity > 1 { quantity -= 1 } else { isHalf = true }
    }

    mutating func stepUp() {
        if isHalf { isHalf = false } else if quantity < 99 { quantity += 1 }
    }
}

extension Entry {
    var count: CupCount { CupCount(quantity: quantity, isHalf: halfCup) }

    /// 잔 수를 바꾼다. 당·카페인은 수량이 곱해진 총량이라 한 잔 값으로 되돌린 뒤 새 잔 수를 곱한다.
    /// 미공개(nil)는 nil 그대로다.
    func setCount(_ newCount: CupCount) {
        let ratio = newCount.cups / count.cups
        sugarG = sugarG.map { $0 * ratio }
        caffeineMg = caffeineMg.map { $0 * ratio }
        quantity = newCount.quantity
        halfCup = newCount.isHalf
    }
}
