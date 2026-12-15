"""Detached Ed25519 signatures for remote catalogs (SPEC §2.3).

The app downloads `data/catalog*.json` from the `catalog-live` branch and keeps it only when
`<name>.sig` verifies against the public key it ships with. The private key never enters the
repo or CI: catalogs are signed locally, CI only verifies.

Signatures cover the bytes GitHub raw serves, which are the LF blobs in git. A Windows checkout
has CRLF in the working tree, so CRLF is folded to LF before signing and verifying.
"""

from __future__ import annotations

import base64
import binascii
from dataclasses import dataclass
from pathlib import Path

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey, Ed25519PublicKey

CATALOG_GLOB = "catalog*.json"
SIGNATURE_SUFFIX = ".sig"
PUBLIC_KEY_FILE = "catalog-signing.pub"


@dataclass(frozen=True)
class SignatureProblem:
    file: str
    reason: str


class CatalogSignatureError(Exception):
    def __init__(self, problems: list[SignatureProblem]) -> None:
        self.problems = problems
        lines = "\n".join(f"- {p.file}: {p.reason}" for p in problems)
        super().__init__(f"catalog signatures failed ({len(problems)}):\n{lines}")


def served_bytes(path: Path) -> bytes:
    return path.read_bytes().replace(b"\r\n", b"\n")


def catalog_files(data_dir: Path) -> list[Path]:
    files = sorted(data_dir.glob(CATALOG_GLOB))
    if not files:
        raise FileNotFoundError(f"no {CATALOG_GLOB} in {data_dir}")
    return files


def signature_path(catalog: Path) -> Path:
    return catalog.with_name(catalog.name + SIGNATURE_SUFFIX)


def load_private_key(path: Path) -> Ed25519PrivateKey:
    key = serialization.load_pem_private_key(path.read_bytes(), password=None)
    if not isinstance(key, Ed25519PrivateKey):
        raise TypeError(f"{path} is {type(key).__name__}, expected an Ed25519 private key")
    return key


def encode_public_key(key: Ed25519PublicKey) -> str:
    raw = key.public_bytes(
        encoding=serialization.Encoding.Raw, format=serialization.PublicFormat.Raw
    )
    return base64.b64encode(raw).decode("ascii")


def load_public_key(path: Path) -> Ed25519PublicKey:
    text = path.read_text(encoding="ascii").strip()
    return Ed25519PublicKey.from_public_bytes(base64.b64decode(text, validate=True))


def sign_catalogs(data_dir: Path, key: Ed25519PrivateKey) -> list[Path]:
    """Writes `<catalog>.sig` (base64 of the 64-byte signature) next to every catalog."""
    published = load_public_key(data_dir / PUBLIC_KEY_FILE)
    if encode_public_key(key.public_key()) != encode_public_key(published):
        raise ValueError(f"private key does not match {data_dir / PUBLIC_KEY_FILE}")
    written: list[Path] = []
    for catalog in catalog_files(data_dir):
        signature = base64.b64encode(key.sign(served_bytes(catalog))).decode("ascii")
        target = signature_path(catalog)
        target.write_bytes(signature.encode("ascii") + b"\n")
        written.append(target)
    return written


def verify_catalogs(data_dir: Path) -> list[Path]:
    """Checks every catalog has a valid signature and no signature is left without its catalog."""
    key = load_public_key(data_dir / PUBLIC_KEY_FILE)
    catalogs = catalog_files(data_dir)
    problems: list[SignatureProblem] = []
    for catalog in catalogs:
        sig_file = signature_path(catalog)
        if not sig_file.exists():
            problems.append(SignatureProblem(catalog.name, f"missing {sig_file.name}"))
            continue
        try:
            signature = base64.b64decode(
                sig_file.read_text(encoding="ascii").strip(), validate=True
            )
            key.verify(signature, served_bytes(catalog))
        except (InvalidSignature, binascii.Error, UnicodeDecodeError):
            problems.append(SignatureProblem(catalog.name, "signature does not match the file"))
    names = {c.name for c in catalogs}
    for orphan in sorted(data_dir.glob(CATALOG_GLOB + SIGNATURE_SUFFIX)):
        if orphan.name.removesuffix(SIGNATURE_SUFFIX) not in names:
            problems.append(SignatureProblem(orphan.name, "no catalog for this signature"))
    if problems:
        raise CatalogSignatureError(problems)
    return catalogs
