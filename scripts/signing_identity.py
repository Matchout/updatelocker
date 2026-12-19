import hashlib, os, sys
from datetime import datetime, timezone
from pathlib import Path
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization as ser
from cryptography.hazmat.primitives.asymmetric import ec

# Signing identity v1. Changing these parameters breaks Android upgrades.
def identity(seed):
    raw = hashlib.scrypt(seed.encode("utf-8"), salt=b"com.example.updatelocker/signing/v1",
                         n=2**17, r=8, p=1, dklen=64, maxmem=256 * 1024**2)
    curve = ec.SECP256R1()
    key = ec.derive_private_key(int.from_bytes(raw, "big") % (curve.group_order - 1) + 1, curve)
    name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "UpdateLocker")])
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
            .public_key(key.public_key()).serial_number(1)
            .not_valid_before(datetime(2020, 1, 1, tzinfo=timezone.utc))
            .not_valid_after(datetime(2120, 1, 1, tzinfo=timezone.utc))
            .sign(key, hashes.SHA256(), ecdsa_deterministic=True))
    return key, cert.public_bytes(ser.Encoding.DER)

# Public test vector. Never publish an APK signed with this key.
sample = "UpdateLocker-CI-test-only-000001"
test_key, test_cert = identity(sample)
if hashlib.sha256(test_cert).hexdigest() != "d21a1e16d170ae41b2877cfd70d5e8ac442d6ba35b4bbae35ec50fb1d8405818":
    raise SystemExit("Signing self-test failed: certificate changed")
if os.environ["GITHUB_EVENT_NAME"] == "workflow_dispatch":
    seed = os.environ.pop("SIGNING_KEY", "")
    if len(seed) < 32 or not seed.isprintable() or seed.strip() != seed or seed == sample:
        raise SystemExit("Set SIGNING_KEY to at least 32 random characters without surrounding whitespace")
    key, cert = identity(seed)
else:
    key, cert = test_key, test_cert
out = Path(sys.argv[1])
(out / "key.pk8").write_bytes(key.private_bytes(ser.Encoding.DER, ser.PrivateFormat.PKCS8, ser.NoEncryption()))
(out / "cert.der").write_bytes(cert)
