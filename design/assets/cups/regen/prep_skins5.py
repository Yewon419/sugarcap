# 새 컵 스킨 5종(2026-12-18 대표님, 비글루 스튜디오 생성) 단계 사진을 make_glass_set.py가 받는
# 2048 정사각 후보(candidates/<단계>_a.png)로 옮긴다.
# 입력 빈 잔이 아메리카노 0% 원본(iced-americano/original/0.png)이라, 단계 사진(대부분 800×1424)을
# 그 2048 프레임에 정합한다: 1/4 크기 가장자리 지도로 배율·자리를 훑어 잡고, 원본 크기에서 ECC(아핀)로 다듬은 뒤
# 기울기·회전은 버리고 가로·세로 배율과 이동만 쓴다. 잔 안쪽은 음료가 달라 정합에서 뺀다.
# 그래서 make_glass_set.py의 FIT은 1이다. 결과 확인용으로 후보 위에 아메리카노 0% 유리 선을 얹은 그림을 check/에 쓴다.
#
# 사용: python prep_skins5.py [세트 ...]   (시스템 파이썬 3.12, cv2)
from __future__ import annotations

import glob
import json
import os
import sys

import cv2
import numpy as np
from numpy.typing import NDArray
from scipy.optimize import minimize

CUPS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(
    CUPS, "..", "..", "..", "SugarCap", "Resources", "Assets.xcassets"
)
SETS = ("peach-tea", "grapefruit", "blue-lemonade", "brown-sugar", "caramel-macchiato")
STEPS = (30, 50, 80, 100)
SIDE = 2048
# 2048 프레임에서 정합에서 뺄 잔 안쪽(옆벽 안쪽, 입구 아래~바닥 위).
INNER = (830, 600, 1235, 1420)
COARSE = 4
# 생성 모델이 잔 자체를 바꾼 세트(불투명 음료, 잔이 넓고 곧아짐). 배경·냅킨에 끌리지 않게, 사진 가장자리
# 거리 지도 위에서 아메리카노 0% 누끼 윤곽이 가장 가깝게 붙는 가로·세로 배율과 이동을 찾는다(챔퍼 정합).
# 잔 띠 ECC는 기울기로 빠져서(2026-12-19 50·80% 기울기 0.08~0.1) 버렸다.
GLASS_ONLY = {"caramel-macchiato"}
CHAMFER_CAP = 25.0
SCALES = np.arange(0.9, 2.6, 0.01)


def read(path: str) -> NDArray[np.uint8]:
    img = cv2.imdecode(np.fromfile(path, dtype=np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise FileNotFoundError(path)
    return np.asarray(img, dtype=np.uint8)


def edges(gray: NDArray[np.uint8]) -> NDArray[np.float32]:
    g = cv2.GaussianBlur(gray.astype(np.float32), (0, 0), 1.5)
    gx = cv2.Sobel(g, cv2.CV_32F, 1, 0, ksize=3)
    gy = cv2.Sobel(g, cv2.CV_32F, 0, 1, ksize=3)
    return np.asarray(cv2.magnitude(gx, gy), dtype=np.float32)


def coarse(
    ref: NDArray[np.float32], img: NDArray[np.float32]
) -> tuple[float, float, float]:
    """사진 → 프레임 배율 s와 사진 원점의 프레임 좌표(x, y)."""
    small_ref = cv2.resize(
        ref, (SIDE // COARSE, SIDE // COARSE), interpolation=cv2.INTER_AREA
    )
    best = (-1.0, 1.0, 0.0, 0.0)
    for s in SCALES:
        w = int(img.shape[1] * s / COARSE)
        h = int(img.shape[0] * s / COARSE)
        if w >= small_ref.shape[1] and h >= small_ref.shape[0]:
            # 사진이 프레임보다 크면 프레임을 사진 안에서 찾는다.
            tpl = small_ref
            big = cv2.resize(img, (w, h), interpolation=cv2.INTER_AREA)
            res = cv2.matchTemplate(big, tpl, cv2.TM_CCOEFF_NORMED)
            _, v, _, loc = cv2.minMaxLoc(res)
            x, y = -loc[0] * COARSE, -loc[1] * COARSE
        elif w <= small_ref.shape[1] and h <= small_ref.shape[0]:
            tpl = cv2.resize(img, (w, h), interpolation=cv2.INTER_AREA)
            res = cv2.matchTemplate(small_ref, tpl, cv2.TM_CCOEFF_NORMED)
            _, v, _, loc = cv2.minMaxLoc(res)
            x, y = loc[0] * COARSE, loc[1] * COARSE
        else:
            continue
        if v > best[0]:
            best = (float(v), float(s), float(x), float(y))
    print(
        f"    coarse score {best[0]:.3f} s {best[1]:.3f} at ({best[2]:.0f}, {best[3]:.0f})"
    )
    return best[1], best[2], best[3]


def refine(
    ref: NDArray[np.float32],
    img: NDArray[np.float32],
    warp: NDArray[np.float32],
    mask: NDArray[np.uint8],
) -> NDArray[np.float32]:
    """사진 좌표 → 프레임 좌표 아핀(가로·세로 배율과 이동만)."""
    # ECC 행렬은 템플릿 좌표 → 입력 좌표라, 사진을 템플릿, 프레임을 입력으로 두면 그대로 사진 → 프레임이다.
    # 마스크는 입력(프레임) 쪽에 걸린다.
    crit = (cv2.TERM_CRITERIA_EPS | cv2.TERM_CRITERIA_COUNT, 200, 1e-6)
    t = img / (img.max() + 1e-6)
    i = ref / (ref.max() + 1e-6)
    _, fwd = cv2.findTransformECC(t, i, warp, cv2.MOTION_AFFINE, crit, mask, 5)
    sx, sy = float(fwd[0, 0]), float(fwd[1, 1])
    print(
        f"    ecc sx {sx:.4f} sy {sy:.4f} shear {fwd[0, 1]:.4f}/{fwd[1, 0]:.4f} "
        f"t ({fwd[0, 2]:.1f}, {fwd[1, 2]:.1f})"
    )
    return np.array([[sx, 0, fwd[0, 2]], [0, sy, fwd[1, 2]]], dtype=np.float32)


def chamfer(
    img: NDArray[np.uint8], pts: NDArray[np.float64], m: NDArray[np.float32]
) -> NDArray[np.float32]:
    """프레임의 윤곽 점을 사진으로 되돌렸을 때 사진 가장자리까지 거리(상한 CHAMFER_CAP)가 가장 작은 행렬."""
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    edge = cv2.Canny(cv2.GaussianBlur(gray, (0, 0), 1.2), 20, 60)
    dist = cv2.distanceTransform(255 - edge, cv2.DIST_L2, 5)
    h, w = dist.shape

    def cost(p: NDArray[np.float64]) -> float:
        sx, sy, tx, ty = p
        q = np.stack([(pts[:, 0] - tx) / sx, (pts[:, 1] - ty) / sy], axis=1)
        qi = np.round(q).astype(np.int64)
        ok = (qi[:, 0] >= 0) & (qi[:, 0] < w) & (qi[:, 1] >= 0) & (qi[:, 1] < h)
        d = np.full(len(q), CHAMFER_CAP)
        d[ok] = np.minimum(dist[qi[ok, 1], qi[ok, 0]], CHAMFER_CAP)
        return float(d.mean())

    p0 = np.array([m[0, 0], m[1, 1], m[0, 2], m[1, 2]], dtype=np.float64)
    before = cost(p0)
    simplex = np.vstack([p0, p0 + np.diag([0.03, 0.03, 30.0, 30.0])])
    res = minimize(
        cost,
        p0,
        method="Nelder-Mead",
        options={
            "xatol": 1e-4,
            "fatol": 1e-4,
            "maxiter": 4000,
            "initial_simplex": simplex,
        },
    )
    sx, sy, tx, ty = res.x
    print(
        f"    chamfer {before:.2f} -> {res.fun:.2f} sx {sx:.4f} sy {sy:.4f} t ({tx:.1f}, {ty:.1f})"
    )
    return np.array([[sx, 0, tx], [0, sy, ty]], dtype=np.float32)


def rimline() -> NDArray[np.uint8]:
    """아메리카노 0% 유리 선을 2048 프레임에 되돌려 놓은 그림(확인용)."""
    with open(os.path.join(CUPS, "transforms.json")) as f:
        t = json.load(f)["0"]
    k = round(SIDE * t["scale"]) / SIDE
    path = os.path.join(ASSETS, "rimline-iced-americano-0.imageset", "0.png")
    line = cv2.imdecode(np.fromfile(path, dtype=np.uint8), cv2.IMREAD_UNCHANGED)
    if line is None:
        raise FileNotFoundError(path)
    a = line[:, :, 3]
    m = np.array([[1 / k, 0, t["dx"] / k], [0, 1 / k, t["dy"] / k]], dtype=np.float32)
    return np.asarray(cv2.warpAffine(a, m, (SIDE, SIDE)), dtype=np.uint8)


def outline() -> NDArray[np.uint8]:
    """아메리카노 0% 누끼 윤곽을 2048 프레임에 되돌려 놓은 선(확인용)."""
    with open(os.path.join(CUPS, "transforms.json")) as f:
        t = json.load(f)["0"]
    k = round(SIDE * t["scale"]) / SIDE
    path = os.path.join(ASSETS, "cutout-iced-americano-0.imageset", "0.png")
    cut = cv2.imdecode(np.fromfile(path, dtype=np.uint8), cv2.IMREAD_UNCHANGED)
    if cut is None:
        raise FileNotFoundError(path)
    a = (cut[:, :, 3] > 128).astype(np.uint8) * 255
    m = np.array([[1 / k, 0, t["dx"] / k], [0, 1 / k, t["dy"] / k]], dtype=np.float32)
    placed = cv2.warpAffine(a, m, (SIDE, SIDE))
    return np.asarray(
        cv2.morphologyEx(placed, cv2.MORPH_GRADIENT, np.ones((5, 5), np.uint8)),
        dtype=np.uint8,
    )


def main() -> None:
    sets = sys.argv[1:] or list(SETS)
    base = read(os.path.join(CUPS, "iced-americano", "original", "0.png"))
    ref = edges(np.asarray(cv2.cvtColor(base, cv2.COLOR_BGR2GRAY), dtype=np.uint8))
    line = outline()
    outside = np.full((SIDE, SIDE), 255, dtype=np.uint8)
    x0, y0, x1, y1 = INNER
    outside[y0:y1, x0:x1] = 0
    contour_pts = np.argwhere(line > 0)[:, ::-1].astype(np.float64)
    for set_id in sets:
        out_dir = os.path.join(CUPS, set_id, "candidates")
        check_dir = os.path.join(CUPS, set_id, "check")
        os.makedirs(out_dir, exist_ok=True)
        os.makedirs(check_dir, exist_ok=True)
        fits: dict[str, list[list[float]]] = {}
        for step in STEPS:
            path = glob.glob(os.path.join(CUPS, set_id, "source", f"{step}.*"))[0]
            img = read(path)
            print(set_id, step, img.shape[1::-1])
            e = edges(np.asarray(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY), dtype=np.uint8))
            s, x, y = coarse(ref, e)
            m = refine(
                ref, e, np.array([[s, 0, x], [0, s, y]], dtype=np.float32), outside
            )
            if set_id in GLASS_ONLY:
                m = chamfer(img, contour_pts, m)
            out = cv2.warpAffine(
                img,
                m,
                (SIDE, SIDE),
                flags=cv2.INTER_LANCZOS4,
                borderMode=cv2.BORDER_REPLICATE,
            )
            ok, buf = cv2.imencode(".png", out)
            if not ok:
                raise RuntimeError(f"PNG 인코딩 실패: {set_id} {step}")
            buf.tofile(os.path.join(out_dir, f"{step}_a.png"))
            fits[str(step)] = [[float(v) for v in row] for row in m]
            chk = out.copy()
            chk[line > 0] = (255, 0, 255)
            chk = cv2.resize(
                chk[300:1700, 500:1550], (525, 700), interpolation=cv2.INTER_AREA
            )
            ok, buf = cv2.imencode(".png", chk)
            if not ok:
                raise RuntimeError(f"PNG 인코딩 실패: check {set_id} {step}")
            buf.tofile(os.path.join(check_dir, f"{step}.png"))
        # 사진 → 2048 프레임 행렬. 대기 영상 맞춤(fit_skins5_idle.py)이 같은 값을 쓴다.
        with open(os.path.join(CUPS, set_id, "fits.json"), "w", newline="\n") as f:
            json.dump(fits, f, indent=1)


if __name__ == "__main__":
    main()
