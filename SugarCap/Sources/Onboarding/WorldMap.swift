import SwiftUI

/// 메뉴 국가 화면 가운데의 세계지도(대표님 2026-12-07 확정 `design/proto/locale-map.html` 실루엣).
/// 좌표는 `Resources/world-map.json`: Natural Earth 1:110m(퍼블릭 도메인)을 Miller 투영으로 옮기고
/// 국경을 지우고 해안을 단순화하고 작은 섬을 뺀 대륙 덩어리다. 대륙 묶음은 `RegionTable`과 같다.
struct WorldMapData: Decodable, Sendable {
    struct Entry: Decodable, Sendable {
        let id: Continent
        let label: [Double]
        let rings: [[[Double]]]
    }

    let width: Double
    let height: Double
    let continents: [Entry]

    enum LoadError: Error {
        case missingResource
    }

    static func load(from bundle: Bundle) throws -> WorldMapData {
        guard let url = bundle.url(forResource: "world-map", withExtension: "json") else {
            throw LoadError.missingResource
        }
        return try JSONDecoder().decode(WorldMapData.self, from: Data(contentsOf: url))
    }

    static let bundled: WorldMapData = {
        do {
            return try load(from: .main)
        } catch {
            fatalError("world-map.json을 읽지 못함: \(error)")
        }
    }()
}

/// 한 대륙의 덩어리들. 지도 좌표(폭 `mapWidth`)를 그려지는 크기에 맞춰 늘린다.
private struct ContinentShape: Shape {
    let rings: [[[Double]]]
    let mapWidth: Double

    func path(in rect: CGRect) -> Path {
        let scale = Double(rect.width) / mapWidth
        var path = Path()
        for ring in rings {
            guard let first = ring.first, first.count == 2 else { continue }
            path.move(to: CGPoint(x: first[0] * scale, y: first[1] * scale))
            for point in ring.dropFirst() where point.count == 2 {
                path.addLine(to: CGPoint(x: point[0] * scale, y: point[1] * scale))
            }
            path.closeSubpath()
        }
        return path
    }
}

/// 대륙을 누르면 `onPick`. 고른 나라의 대륙은 먹색, 이름은 그 위에 흰 글자.
struct WorldMap: View {
    let selected: Continent?
    let onPick: (Continent) -> Void

    private let data = WorldMapData.bundled
    private static let land = Color(red: 0xD4 / 255, green: 0xD4 / 255, blue: 0xD8 / 255)

    var body: some View {
        GeometryReader { proxy in
            let scale = Double(proxy.size.width) / data.width
            ZStack(alignment: .topLeading) {
                ForEach(data.continents, id: \.id) { entry in
                    continent(entry, scale: scale)
                }
                ForEach(data.continents, id: \.id) { entry in
                    label(entry.id, on: entry.id == selected)
                        .position(x: entry.label[0] * scale, y: entry.label[1] * scale)
                }
            }
        }
        .aspectRatio(data.width / data.height, contentMode: .fit)
    }

    /// 덩어리 테두리를 같은 색으로 둥글게 칠해 모서리를 녹인다(시안의 stroke 2.6, round).
    private func continent(_ entry: WorldMapData.Entry, scale: Double) -> some View {
        let shape = ContinentShape(rings: entry.rings, mapWidth: data.width)
        let isOn: Bool = entry.id == selected
        let color: Color = isOn ? Color.ink : Self.land
        let traits: AccessibilityTraits = isOn ? [.isButton, .isSelected] : [.isButton]
        let outline = StrokeStyle(lineWidth: 2.6 * scale, lineJoin: .round)
        return shape
            .fill(color)
            .overlay(shape.stroke(color, style: outline))
            .contentShape(shape)
            .onTapGesture { onPick(entry.id) }
            .accessibilityElement()
            .accessibilityLabel(entry.id.name)
            .accessibilityAddTraits(traits)
            .accessibilityAction { onPick(entry.id) }
            .accessibilityIdentifier("locale-continent-\(entry.id.rawValue)")
    }

    /// 글자 둘레를 바탕색으로 감싸 지도 위에서도 읽힌다(시안의 paint-order stroke).
    private func label(_ continent: Continent, on isOn: Bool) -> some View {
        let halo: Color = isOn ? .ink : .wall
        return Text(continent.name)
            .font(AppFont.pretendardFixed(12, .bold))
            .foregroundStyle(isOn ? Color.white : Color.ink)
            .fixedSize()
            .shadow(color: halo, radius: 0, x: 1, y: 0)
            .shadow(color: halo, radius: 0, x: -1, y: 0)
            .shadow(color: halo, radius: 0, x: 0, y: 1)
            .shadow(color: halo, radius: 0, x: 0, y: -1)
            .shadow(color: halo, radius: 1.5)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}
