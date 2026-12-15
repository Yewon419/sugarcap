from __future__ import annotations

import base64
from pathlib import Path

import pytest
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

from sugarcap_scrape.signing import (
    PUBLIC_KEY_FILE,
    CatalogSignatureError,
    encode_public_key,
    sign_catalogs,
    verify_catalogs,
)

DATA = Path(__file__).resolve().parents[3] / "data"


def _data_dir(tmp_path: Path, key: Ed25519PrivateKey) -> Path:
    (tmp_path / PUBLIC_KEY_FILE).write_text(encode_public_key(key.public_key()) + "\n")
    (tmp_path / "catalog.json").write_bytes(b'{"built_at": "2026-12-15T00:00:00Z"}\n')
    (tmp_path / "catalog-us.json").write_bytes(b'{\n  "built_at": "2026-12-15T00:00:00Z"\n}\n')
    return tmp_path


def _problems(data: Path) -> list[tuple[str, str]]:
    with pytest.raises(CatalogSignatureError) as caught:
        verify_catalogs(data)
    return [(p.file, p.reason) for p in caught.value.problems]


def test_repo_catalogs_are_signed() -> None:
    """Fails after a catalog rebuild until `python -m sugarcap_scrape.sign` is run."""
    assert {p.name for p in verify_catalogs(DATA)} == {p.name for p in DATA.glob("catalog*.json")}


def test_signed_catalogs_verify(tmp_path: Path) -> None:
    key = Ed25519PrivateKey.generate()
    data = _data_dir(tmp_path, key)
    sign_catalogs(data, key)
    assert [p.name for p in verify_catalogs(data)] == ["catalog-us.json", "catalog.json"]


def test_crlf_checkout_verifies_like_the_lf_blob(tmp_path: Path) -> None:
    key = Ed25519PrivateKey.generate()
    data = _data_dir(tmp_path, key)
    sign_catalogs(data, key)
    us = data / "catalog-us.json"
    lf = us.read_bytes()
    us.write_bytes(lf.replace(b"\n", b"\r\n"))
    verify_catalogs(data)
    signature = base64.b64decode((data / "catalog-us.json.sig").read_text().strip())
    key.public_key().verify(signature, lf)


def test_edited_catalog_fails(tmp_path: Path) -> None:
    key = Ed25519PrivateKey.generate()
    data = _data_dir(tmp_path, key)
    sign_catalogs(data, key)
    (data / "catalog.json").write_bytes(b'{"built_at": "2026-12-16T00:00:00Z"}\n')
    assert _problems(data) == [("catalog.json", "signature does not match the file")]


def test_missing_and_orphan_signatures_fail(tmp_path: Path) -> None:
    key = Ed25519PrivateKey.generate()
    data = _data_dir(tmp_path, key)
    sign_catalogs(data, key)
    (data / "catalog.json.sig").unlink()
    (data / "catalog-xx.json.sig").write_text("AAAA\n")
    assert _problems(data) == [
        ("catalog.json", "missing catalog.json.sig"),
        ("catalog-xx.json.sig", "no catalog for this signature"),
    ]


def test_garbage_signature_fails(tmp_path: Path) -> None:
    key = Ed25519PrivateKey.generate()
    data = _data_dir(tmp_path, key)
    sign_catalogs(data, key)
    (data / "catalog.json.sig").write_text("not base64!\n")
    assert _problems(data) == [("catalog.json", "signature does not match the file")]


def test_other_key_cannot_sign(tmp_path: Path) -> None:
    data = _data_dir(tmp_path, Ed25519PrivateKey.generate())
    with pytest.raises(ValueError, match="does not match"):
        sign_catalogs(data, Ed25519PrivateKey.generate())


def test_signature_by_other_key_fails(tmp_path: Path) -> None:
    key = Ed25519PrivateKey.generate()
    data = _data_dir(tmp_path, key)
    sign_catalogs(data, key)
    impostor = Ed25519PrivateKey.generate()
    forged = base64.b64encode(impostor.sign((data / "catalog.json").read_bytes()))
    (data / "catalog.json.sig").write_bytes(forged + b"\n")
    assert _problems(data) == [("catalog.json", "signature does not match the file")]
