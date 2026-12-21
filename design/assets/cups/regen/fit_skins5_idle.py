# 새 컵 스킨 5종(2026-12-18) 대기 루프 원본(비글루 스튜디오, <세트>/idle/<단계>_vigloo_raw.mp4)을
# 9x16 캔버스(937×1666)에 맞춰 make_idle_patch.py(--bottom 1800)로 패치를 만든다.
# 영상은 단계 사진(source/<단계>.*)을 시작·끝으로 뽑아 사진을 그대로 줄인 구도라, 영상 → 사진 크기 배율 뒤
# prep_skins5.py가 남긴 사진 → 2048 프레임 행렬(<세트>/fits.json), 그다음 make_glass_set.py의 자르기
# (transforms.json "0")를 건다. 그러면 make_glass_set.py가 만든 9x16 사진과 같은 자리다.
# 첫 프레임과 사진의 어긋남은 이동 ECC로 재서 출력한다(크면 구도가 다르다는 뜻이라 멈춘다).
# 이음새는 fit_glass_soda_idle.py처럼 잔 밖 양옆 띠 평균을 첫 프레임에 맞추고 끝 BLEND 프레임을 섞는다.
# 순서: prep_skins5.py → make_glass_set.py <세트> → 이 스크립트 <세트> [단계 ...]
#
# 사용: python fit_skins5_idle.py <세트> [단계 ...]   (시스템 파이썬 3.12, cv2·ffmpeg)
from __future__ import annotations

import glob
import json
import os
import subprocess
import sys
import tempfile

import cv2
import numpy as np
from numpy.typing import NDArray

from fit_glass_soda_idle import even_out, read_frames

CUPS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CANVAS_W, CANVAS_H = 937, 1666
SIDE = 2048
BOTTOM = "1800"
MAX_SHIFT = 3.0


def video_to_canvas(set_id: str, step: int, w: int, h: int) -> NDArray[np.float32]:
    photo = glob.glob(os.path.join(CUPS, set_id, "source", f"{step}.*"))[0]
    img = cv2.imdecode(np.fromfile(photo, dtype=np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise FileNotFoundError(photo)
    pw, ph = img.shape[1], img.shape[0]
    with open(os.path.join(CUPS, set_id, "fits.json")) as f:
        m = np.array(json.load(f)[str(step)], dtype=np.float64)
    with open(os.path.join(CUPS, "transforms.json")) as f:
        t = json.load(f)["0"]
    k = round(SIDE * t["scale"]) / SIDE
    sx, sy = pw / w, ph / h
    return np.array(
        [
            [m[0, 0] * sx * k, 0, m[0, 2] * k - t["dx"]],
            [0, m[1, 1] * sy * k, m[1, 2] * k - t["dy"]],
        ],
        dtype=np.float32,
    )


def first_frame_shift(set_id: str, step: int, frame: NDArray[np.float32]) -> float:
    """첫 프레임(사진 크기로 늘림)과 사진의 이동 어긋남(px)."""
    photo = glob.glob(os.path.join(CUPS, set_id, "source", f"{step}.*"))[0]
    img = cv2.imdecode(np.fromfile(photo, dtype=np.uint8), cv2.IMREAD_GRAYSCALE)
    if img is None:
        raise FileNotFoundError(photo)
    g = cv2.cvtColor(np.asarray(np.round(frame), dtype=np.uint8), cv2.COLOR_BGR2GRAY)
    g = cv2.resize(g, (img.shape[1], img.shape[0]), interpolation=cv2.INTER_CUBIC)
    warp = np.eye(2, 3, dtype=np.float32)
    crit = (cv2.TERM_CRITERIA_EPS | cv2.TERM_CRITERIA_COUNT, 100, 1e-5)
    _, found = cv2.findTransformECC(
        img.astype(np.float32),
        g.astype(np.float32),
        warp,
        cv2.MOTION_TRANSLATION,
        crit,
        np.full(img.shape, 255, dtype=np.uint8),
        5,
    )
    return float(np.hypot(found[0, 2], found[1, 2]))


def fit_video(set_id: str, step: int, out: str) -> None:
    raw = os.path.join(CUPS, set_id, "idle", f"{step}_vigloo_raw.mp4")
    frames, fps = read_frames(raw)
    h, w = frames[0].shape[:2]
    shift = first_frame_shift(set_id, step, frames[0])
    if shift > MAX_SHIFT:
        raise RuntimeError(f"{set_id} {step}: 첫 프레임이 사진과 {shift:.1f}px 어긋남")
    m = video_to_canvas(set_id, step, w, h)
    seam_before = float(np.abs(frames[0] - frames[-1]).mean())
    frames = even_out(frames)
    seam_after = float(np.abs(frames[0] - frames[-1]).mean())
    with tempfile.TemporaryDirectory() as tmp:
        for i, f in enumerate(frames):
            warped = cv2.warpAffine(
                np.asarray(np.round(f), dtype=np.uint8),
                m,
                (CANVAS_W, CANVAS_H),
                flags=cv2.INTER_LANCZOS4,
                borderMode=cv2.BORDER_REPLICATE,
            )
            ok, buf = cv2.imencode(".png", warped)
            if not ok:
                raise RuntimeError(f"PNG 인코딩 실패: {raw} {i}")
            buf.tofile(os.path.join(tmp, f"f{i:04d}.png"))
        cmd = [
            "ffmpeg",
            "-y",
            "-loglevel",
            "error",
            "-framerate",
            str(fps),
            "-i",
            os.path.join(tmp, "f%04d.png"),
            "-c:v",
            "libx264rgb",
            "-qp",
            "0",
            out,
        ]
        subprocess.run(cmd, check=True)
    print(
        set_id,
        step,
        len(frames),
        "frames",
        (w, h),
        "shift",
        round(shift, 2),
        "seam",
        round(seam_before, 2),
        "->",
        round(seam_after, 2),
    )


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("사용: python fit_skins5_idle.py <세트> [단계 ...]")
    set_id = sys.argv[1]
    steps = [int(a) for a in sys.argv[2:]] or [30, 50, 80, 100]
    patch = os.path.join(CUPS, "make_idle_patch.py")
    with tempfile.TemporaryDirectory() as tmp:
        for step in steps:
            video = os.path.join(tmp, f"{step}.mkv")
            fit_video(set_id, step, video)
            cmd = [sys.executable, patch, set_id, str(step), video, "--bottom", BOTTOM]
            subprocess.run(cmd, check=True)


if __name__ == "__main__":
    main()
