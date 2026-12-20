# 오늘 화면 큰 숫자(CupHero)를 가리는 토핑 마스크 만들기(대표님 베타 피드백 2026-10-31, 빌드 362
# "망고랑 이파리 글자 위에 올라가게", "크림이 글자 위로").
# 숫자는 잔 뒤에 서 있다. 유리는 비치니 유리 선만 숫자를 끊지만(`make_rim_lines.py`), 입구 위로 솟거나 입구를 채운
# 불투명한 토핑(과일·잎·크림·시럽)은 숫자를 통째로 가린다.
# 세 가지 단서를 합친다.
#   1) 색: 채도가 높거나 어두운 픽셀(망고·잎·초코 시럽). 흰 벽·유리는 무채색·밝음이라 안 걸린다.
#   2) 누끼: 이 단계 누끼에서 빈 잔(0%) 누끼를 뺀 곳 = 잔 밖으로 솟은 것(프라페 크림 산).
#      망고는 누끼가 입구에서 잘려 있어 1)로 잡는다.
#   3) 흰 크림 윗면: 벽과 색이 같아 1)·2)로 못 잡는다. `SURFACE`에 잰 크림 윗면(사진 높이 비율)부터
#      입구 타원 안을 채운다. 크림 윗면 타원은 입구 타원을 그만큼 내린 것으로 본다. 윗면 아래로는 입구 앞
#      호 밑, 유리 너머로 보이는 크림·음료 띠도 불투명하니 빈 잔 누끼 안을 숫자 바닥까지 채운다(빌드 372
#      "글자가 아인슈패너 뚫고나오는데", "초코프라페도 뚫고나오는데": 입구 타원 안만 채워 이 띠로 숫자가 비쳤다).
#   4) 미색 크림 윗면(`WARM_SURFACE`): 크림이 입구 바로 아래까지 찬 단계는 크림 윗면이 입구 안쪽으로 한 겹
#      작게 들어가 그 사이 유리 띠로 숫자가 비쳐야 한다(대표님 2026-11-03). 입구 타원을 내리는 3)으로는 이
#      띠까지 덮어서, 크림의 따뜻한 색(빨강-파랑, 유리·벽은 무채색)으로 윗면을 잡고 그 볼록 껍질을 채운다.
#      윗면이 가장 넓은 높이 아래는 유리 너머가 크림 몸통이라 빈 잔 누끼 안을 숫자 바닥까지 채운다.
# 숫자 바닥(사진 0.33) 아래는 숫자가 없어 자른다. 산출물 = 흰색 + 알파 PNG, 원본 캔버스 그대로.
# 토핑이 없는 단계는 에셋을 만들지 않는다(앱은 `topping-*`이 있을 때만 그린다).
#
# 사용: python make_hero_toppings.py   (cv2 필요, 리포 .venv에는 없어 시스템 파이썬)
from __future__ import annotations

import json
import os
import shutil

import cv2
import numpy as np
from numpy.typing import NDArray

from make_rim_lines import fit_rim, read_image, smooth_edges, write_image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ASSETS = os.path.join(REPO, "SugarCap", "Resources", "Assets.xcassets")
STEPS = (30, 50, 80, 100)
# 토핑이 숫자 자리까지 올라오는 세트만. 나머지 세트는 수면이 숫자 바닥보다 아래다.
SETS = (
    "choco-frappe",
    "mango",
    "einspanner",
    "glass-soda",
    "glass-beans",
    *("peach-tea", "grapefruit", "blue-lemonade", "brown-sugar", "caramel-macchiato"),
)
# 세트 → 토핑을 보는 단계(없으면 `STEPS`). 유리 공예 잔은 편집 사진이라 입구 테두리 선이 진해 색 단서(1)에
# 걸리는데, 숫자 자리까지 솟는 건 100%(민트·오렌지, 원두 더미)뿐이다(2026-11-05).
SET_STEPS: dict[str, tuple[int, ...]] = {
    "glass-soda": (100,),
    "glass-beans": (100,),
    # 새 컵 스킨 5종(2026-12-19)도 숫자 자리까지 오는 건 100%(얼음·민트·거품)뿐이다.
    **{
        s: (100,)
        for s in (
            "peach-tea",
            "grapefruit",
            "blue-lemonade",
            "brown-sugar",
            "caramel-macchiato",
        )
    },
}
# 세트 → 단계 → 흰 크림 윗면(사진 높이 비율, 가운데 열). `IdleCast.swift` `liquid`와 같은 값이고, 프라페 100%는
# 크림이 입구를 덮어 입구 뒤 가장자리(`chocoFrappe.rim[100].back`, 아메리카노 잔 값)를 쓴다.
SURFACE: dict[str, dict[int, float]] = {
    "einspanner": {80: 0.32},
    "choco-frappe": {100: 0.2683},
    # 원두 더미는 콩 사이 틈으로 숫자가 비쳐 콩을 뚫고 들어간 것처럼 보였다(베타 피드백 빌드 453 대표님
    # "숫자가 유리원두 뚫는다"). 맨 위 콩 윗변 높이로 메운다.
    "glass-beans": {100: 0.30},
    # 따뜻한 카라멜 마키아또 100%는 흰 거품이 입구 위로 볼록 솟는다. 거품 꼭대기(뒤 가장자리)를 눈으로 쟀다.
    "caramel-macchiato": {100: 0.236},
}
# 크림 윗면을 색으로 잡는 단계(4). 아인슈페너 100%는 `SURFACE` 0.30(입구 타원 가운데)이면 거품 위쪽 절반이
# 비고(빌드 372), 입구 뒤 가장자리면 입구와 크림 사이 유리 띠까지 덮었다(2026-11-03).
WARM_SURFACE = frozenset({("einspanner", 100)})
# 색 단서(1)를 대기 영상(`CupIdle/<에셋>-idle.mp4`) 모든 프레임에서도 보는 단계. 영상 속 토핑이 사진보다 높이 떠
# 숫자 아래 끝이 오렌지 위로 비쳤다(베타 피드백 빌드 418 대표님 "오렌지도 숫자 위에 있어야돼", 2026-11-06 CI에서
# 사진은 오렌지 윗변 0.318, 영상은 0.313).
# 블루 레몬에이드 100%는 영상 속 민트가 입구 위를 한 바퀴 돌아, 전 프레임을 합치면 민트가 없는 순간에도
# 숫자 단위(g, /50 g)가 빈 배경에서 잘렸다(2026-12-20 CI). 사진 한 장만 본다.
VIDEO_STEPS = frozenset(
    {
        ("glass-soda", 100),
        *(
            (s, 100)
            for s in (
                "peach-tea",
                "grapefruit",
                "brown-sugar",
                "caramel-macchiato",
            )
        ),
    }
)
IDLE = os.path.join(REPO, "SugarCap", "Resources", "CupIdle")
# 위 단계에서는 오렌지 껍질 안쪽 흰 속(채도 25~70, 색상 주황)도 토핑으로 본다. 유리·벽은 채도 15 아래다.
PEEL_HUE = 25  # HSV H(0~180). 이 이하가 주황·노랑 쪽
PEEL_SATURATION = 22
PEEL_VALUE = 150
WARM = 6  # 빨강 - 파랑. 이 이상이면 미색 크림(크림 6~13, 유리 띠·벽 -6~2)
BOTTOM = 0.33  # 숫자 바닥(CupHero.baselineRatio 0.328) 바로 아래
SATURATION = 70  # HSV S(0~255). 이보다 진하면 토핑 색
DARK = 110  # HSV V. 이보다 어두우면 토핑(초코 시럽)
CLOSE = 7  # 토핑 덩어리 안 틈(망고 조각 사이 하이라이트 등)을 메우는 지름(px)
SPECK = 300  # 이보다 작은 덩어리(px)는 잡티
RISEN_MARGIN = 4  # 누끼 차이를 보는 아래끝 = 입구 타원 위끝 - 이 값(px)


def photo_path(cup_set: str, step: int) -> str:
    folder = os.path.join(ASSETS, f"cup-{cup_set}-{step}.imageset")
    names = [n for n in os.listdir(folder) if n.endswith((".png", ".jpg"))]
    if len(names) != 1:
        raise RuntimeError(f"단계 사진이 1장이 아님: {folder} {names}")
    return os.path.join(folder, names[0])


def cutout_alpha(cup_set: str, step: int) -> NDArray[np.uint8]:
    path = os.path.join(ASSETS, f"cutout-{cup_set}-{step}.imageset", f"{step}.png")
    img = read_image(path, cv2.IMREAD_UNCHANGED)
    if img.ndim != 3 or img.shape[2] != 4:
        raise RuntimeError(f"누끼에 알파가 없음: {path}")
    return np.asarray(img[:, :, 3], dtype=np.uint8)


def rim_ellipse(
    cup_set: str, step: int
) -> tuple[tuple[float, float], tuple[float, float], float]:
    path = os.path.join(ASSETS, f"rimline-{cup_set}-{step}.imageset", f"{step}.png")
    alpha = read_image(path, cv2.IMREAD_UNCHANGED)[:, :, 3]
    return fit_rim(alpha > 128)


def surface_fill(
    shape: tuple[int, int],
    ellipse: tuple[tuple[float, float], tuple[float, float], float],
    surface: float,
    glass: NDArray[np.bool_],
) -> NDArray[np.bool_]:
    """크림 윗면 아래: 입구 타원 안은 윗면 타원(입구 타원을 윗면까지 내린 것)의 위끝 아래, 입구 타원 밖은
    빈 잔 누끼(`glass`) 안에서 윗면 타원 가운데 아래를 채운다."""
    height = shape[0]
    (cx, cy), (w, h), angle = ellipse
    opening = np.zeros(shape, dtype=np.uint8)
    cv2.ellipse(opening, ((cx, cy), (w, h), angle), 1, -1)
    back = cy - min(w, h) / 2  # 입구 뒤 가장자리(가운데 열) ≈ 타원 위끝
    drop = surface * height - back
    lowered = np.zeros(shape, dtype=np.uint8)
    cv2.ellipse(lowered, ((cx, cy + drop), (w, h), angle), 1, -1)
    below = np.zeros(shape, dtype=bool)
    below[int(cy + drop) :, :] = True
    return ((opening > 0) & ((lowered > 0) | below)) | (glass & below)


def warm_surface(
    photo: NDArray[np.uint8],
    ellipse: tuple[tuple[float, float], tuple[float, float], float],
    glass: NDArray[np.bool_],
) -> NDArray[np.bool_]:
    """입구 타원 안 미색 크림 윗면의 볼록 껍질 + 윗면이 가장 넓은 높이 아래 빈 잔 누끼 안."""
    height, width = photo.shape[:2]
    opening = np.zeros((height, width), dtype=np.uint8)
    cv2.ellipse(opening, ellipse, 1, -1)
    warm = photo[:, :, 2].astype(np.int16) - photo[:, :, 0].astype(np.int16) >= WARM
    region = (warm & (opening > 0)).astype(np.uint8)
    kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (CLOSE, CLOSE))
    region = np.asarray(
        cv2.morphologyEx(region, cv2.MORPH_OPEN, kernel), dtype=np.uint8
    )
    count, labels, stats, _ = cv2.connectedComponentsWithStats(region, connectivity=8)
    if count < 2:
        raise RuntimeError("입구 안에 미색 크림이 없음")
    largest = 1 + int(np.argmax(stats[1:, cv2.CC_STAT_AREA]))
    points = np.argwhere(labels == largest)[:, ::-1].astype(np.int32)
    hull = np.zeros((height, width), dtype=np.uint8)
    cv2.fillConvexPoly(hull, cv2.convexHull(points), 1)
    widest = int(np.argmax((hull > 0).sum(axis=1)))
    below = np.zeros((height, width), dtype=bool)
    below[widest:, :] = True
    return (hull > 0) | (glass & below)


def colored_of(image: NDArray[np.uint8]) -> NDArray[np.bool_]:
    hsv = cv2.cvtColor(image, cv2.COLOR_BGR2HSV)
    return np.asarray((hsv[:, :, 1] > SATURATION) | (hsv[:, :, 2] < DARK), dtype=bool)


def peel_of(image: NDArray[np.uint8]) -> NDArray[np.bool_]:
    hsv = cv2.cvtColor(image, cv2.COLOR_BGR2HSV)
    return np.asarray(
        (hsv[:, :, 0] <= PEEL_HUE)
        & (hsv[:, :, 1] >= PEEL_SATURATION)
        & (hsv[:, :, 2] >= PEEL_VALUE),
        dtype=bool,
    )


def video_colored(cup_set: str, step: int, shape: tuple[int, int]) -> NDArray[np.bool_]:
    """대기 영상 모든 프레임의 색 단서(+ 오렌지 속)를 합쳐 사진 캔버스에 놓는다(영상 마스크 안만)."""
    base = f"cup-{cup_set}-{step}-idle"
    with open(os.path.join(IDLE, f"{base}.json"), encoding="utf-8") as f:
        place = json.load(f)
    x, y, w, h = (int(place[k]) for k in ("x", "y", "width", "height"))
    mask_path = os.path.join(ASSETS, f"{base}-mask.imageset", "mask.png")
    shown = read_image(mask_path, cv2.IMREAD_UNCHANGED)[:, :, 3] > 128
    capture = cv2.VideoCapture(os.path.join(IDLE, f"{base}.mp4"))
    if not capture.isOpened():
        raise RuntimeError(f"대기 영상을 못 엶: {base}.mp4")
    union = np.zeros((h, w), dtype=bool)
    frames = 0
    while True:
        ok, frame = capture.read()
        if not ok:
            break
        if frame.shape[:2] != (h, w):
            raise RuntimeError(
                f"영상 크기가 배치와 다름: {base} {frame.shape[:2]} != {(h, w)}"
            )
        image = np.asarray(frame, dtype=np.uint8)
        union |= colored_of(image) | peel_of(image)
        frames += 1
    capture.release()
    if frames == 0:
        raise RuntimeError(f"대기 영상에 프레임이 없음: {base}.mp4")
    if shown.shape != (h, w):
        raise RuntimeError(f"영상 마스크 크기가 배치와 다름: {base}")
    out = np.zeros(shape, dtype=bool)
    out[y : y + h, x : x + w] = union & shown
    return out


def topping(cup_set: str, step: int) -> NDArray[np.uint8]:
    photo = read_image(photo_path(cup_set, step), cv2.IMREAD_COLOR)
    height, width = photo.shape[:2]
    cut = cutout_alpha(cup_set, step)
    empty = cutout_alpha(cup_set, 0)
    if cut.shape != (height, width) or empty.shape != (height, width):
        raise RuntimeError(f"누끼와 사진 크기가 다름: {cup_set} {step}")
    colored = colored_of(photo)
    if (cup_set, step) in VIDEO_STEPS:
        colored |= peel_of(photo) | video_colored(cup_set, step, (height, width))
    # 누끼 차이는 입구 타원 위끝보다 위에서만 본다. 아래에서는 단계마다 잔 자리가 몇 px 어긋나
    # 유리 테두리 띠가 통째로 잡혔다(프라페 30~80, 망고·아인슈페너 50 오른쪽 끝).
    ellipse = rim_ellipse(cup_set, step)
    (_, cy), (ew, eh), _ = ellipse
    risen = (cut > 128) & (empty <= 128)
    risen[max(0, int(cy - min(ew, eh) / 2) - RISEN_MARGIN) :, :] = False
    mask = colored | risen
    surface = SURFACE.get(cup_set, {}).get(step)
    if surface is not None:
        mask |= surface_fill((height, width), ellipse, surface, empty > 128)
    if (cup_set, step) in WARM_SURFACE:
        mask |= warm_surface(photo, ellipse, empty > 128)
    mask[int(BOTTOM * height) :, :] = False
    kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (CLOSE, CLOSE))
    solid = cv2.morphologyEx(mask.astype(np.uint8), cv2.MORPH_CLOSE, kernel)
    count, labels, stats, _ = cv2.connectedComponentsWithStats(solid, connectivity=8)
    keep = np.zeros(count, dtype=bool)
    keep[1:] = stats[1:, cv2.CC_STAT_AREA] >= SPECK
    kept = keep[labels]
    # 덩어리 안 구멍(크림 결 사이 밝은 틈)을 메운다.
    filled = kept.astype(np.uint8)
    flood = filled.copy()
    pad = np.zeros((height + 2, width + 2), dtype=np.uint8)
    cv2.floodFill(flood, pad, (0, 0), 1)
    filled = filled | (1 - flood)
    filled[int(BOTTOM * height) :, :] = 0
    return (smooth_edges(filled > 0) * 255).astype(np.uint8)


def main() -> None:
    for cup_set in SETS:
        for step in SET_STEPS.get(cup_set, STEPS):
            alpha = topping(cup_set, step)
            folder = os.path.join(ASSETS, f"topping-{cup_set}-{step}.imageset")
            pixels = int((alpha > 0).sum())
            if pixels == 0:
                if os.path.isdir(folder):
                    shutil.rmtree(folder)
                print(cup_set, step, "없음")
                continue
            out = np.zeros((*alpha.shape, 4), dtype=np.uint8)
            out[:, :, :3] = 255
            out[:, :, 3] = alpha
            os.makedirs(folder, exist_ok=True)
            write_image(os.path.join(folder, f"{step}.png"), out)
            contents = {
                "images": [{"filename": f"{step}.png", "idiom": "universal"}],
                "info": {"author": "xcode", "version": 1},
            }
            with open(
                os.path.join(folder, "Contents.json"),
                "w",
                encoding="utf-8",
                newline="\n",
            ) as f:
                json.dump(contents, f, indent=2)
                f.write("\n")
            print(cup_set, step, pixels)


if __name__ == "__main__":
    main()
