"""Собственный центр сертификации панели.
Панель и агенты нод общаются только по взаимному TLS (mTLS): агент принимает команды лишь от
клиента с сертификатом нашего CA, а панель проверяет, что говорит именно со своей нодой."""
import datetime as dt
import ipaddress
import os
import ssl

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

from .config import PKI_DIR

CA_KEY, CA_CRT = PKI_DIR / "ca.key", PKI_DIR / "ca.crt"
CL_KEY, CL_CRT = PKI_DIR / "panel.key", PKI_DIR / "panel.crt"


def _key():
    return ec.generate_private_key(ec.SECP256R1())


def _pem_key(k) -> bytes:
    return k.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                           serialization.NoEncryption())


def _write(path, data: bytes, secret=False):
    path.write_bytes(data)
    if secret:
        os.chmod(path, 0o600)


def _name(cn):
    return x509.Name([x509.NameAttribute(NameOID.ORGANIZATION_NAME, "BlackDemon"),
                      x509.NameAttribute(NameOID.COMMON_NAME, cn)])


def _now():
    return dt.datetime.now(dt.timezone.utc)


def ensure_ca():
    PKI_DIR.mkdir(parents=True, exist_ok=True)
    if CA_KEY.exists() and CL_CRT.exists():
        return
    ca = _key()
    name = _name("BlackDemon Control CA")
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(ca.public_key())
            .serial_number(x509.random_serial_number()).not_valid_before(_now() - dt.timedelta(days=1))
            .not_valid_after(_now() + dt.timedelta(days=3650))
            .add_extension(x509.BasicConstraints(ca=True, path_length=0), critical=True)
            .add_extension(x509.KeyUsage(False, False, False, False, False, True, True, False, False), critical=True)
            .add_extension(x509.SubjectKeyIdentifier.from_public_key(ca.public_key()), critical=False)
            .sign(ca, hashes.SHA256()))
    _write(CA_KEY, _pem_key(ca), True)
    _write(CA_CRT, cert.public_bytes(serialization.Encoding.PEM))
    key, crt = issue("bd-panel", [], client=True)
    _write(CL_KEY, key, True)
    _write(CL_CRT, crt)


def issue(cn: str, hosts: list[str], client: bool = False) -> tuple[bytes, bytes]:
    ca_key = serialization.load_pem_private_key(CA_KEY.read_bytes(), None)
    ca_crt = x509.load_pem_x509_certificate(CA_CRT.read_bytes())
    k = _key()
    b = (x509.CertificateBuilder().subject_name(_name(cn)).issuer_name(ca_crt.subject).public_key(k.public_key())
         .serial_number(x509.random_serial_number()).not_valid_before(_now() - dt.timedelta(days=1))
         .not_valid_after(_now() + dt.timedelta(days=3650))
         .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
         .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.CLIENT_AUTH if client
                                               else ExtendedKeyUsageOID.SERVER_AUTH]), critical=False)
         .add_extension(x509.KeyUsage(True, False, False, False, True, False, False, False, False), critical=True)
         .add_extension(x509.SubjectKeyIdentifier.from_public_key(k.public_key()), critical=False)
         .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(ca_key.public_key()), critical=False))
    if hosts:
        sans = []
        for h in hosts:
            try:
                sans.append(x509.IPAddress(ipaddress.ip_address(h)))
            except ValueError:
                sans.append(x509.DNSName(h))
        b = b.add_extension(x509.SubjectAlternativeName(sans), critical=False)
    crt = b.sign(ca_key, hashes.SHA256())
    return _pem_key(k), crt.public_bytes(serialization.Encoding.PEM)


def client_context() -> ssl.SSLContext:
    ctx = ssl.create_default_context(ssl.Purpose.SERVER_AUTH, cafile=str(CA_CRT))
    ctx.load_cert_chain(str(CL_CRT), str(CL_KEY))
    ctx.minimum_version = ssl.TLSVersion.TLSv1_3
    return ctx
