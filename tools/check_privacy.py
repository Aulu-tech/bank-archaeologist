"""Scan shareable files without printing matched private values."""
import argparse
import getpass
import io
from pathlib import Path
import re
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
EXCLUDED = {'.git', '.gradle', 'build', '.idea', '.vscode', '__pycache__',
            '.runelite', '.kawaii-tools', '.codex', '.agents', '.venv'}
PATTERNS = {
    'absolute home-directory path': [
        rb'(?i)\b[A-Z]:[\\/]+Users[\\/]+[^\\/\s<>"\x00]+',
        rb'/(?:home|Users)/[A-Za-z0-9_.-]+',
    ],
    'possible credential': [
        rb'gh[pousr]_[A-Za-z0-9]{30,}',
        rb'github_pat_[A-Za-z0-9_]{30,}',
        rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',
        rb'(?i)(?:access_token|refresh_token|session_token|password)\s*[=:]\s*["\x27]?[A-Za-z0-9_./+-]{20,}',
    ],
}
SENSITIVE_SUFFIXES = {'.log', '.jks', '.p12', '.key', '.pem'}


def inspect_bytes(data):
    candidates = (data, data.replace(b'\x00', b''))
    reasons = []
    for reason, patterns in PATTERNS.items():
        if any(re.search(pattern, candidate) for pattern in patterns for candidate in candidates):
            reasons.append(reason)
    return reasons


def inspect_file(path, label=None):
    label = label or path.name
    name = path.name.lower()
    findings = []
    if (name.startswith(('credentials', 'secrets', '.env', 'hs_err_pid', 'replay_pid'))
            or name in {'id_rsa', 'id_ed25519'} or '.local.' in name
            or path.suffix.lower() in SENSITIVE_SUFFIXES):
        findings.append((label, 'local or sensitive filename'))
    data = path.read_bytes()
    findings.extend((label, reason) for reason in inspect_bytes(data))
    if path.suffix.lower() in {'.jar', '.zip'}:
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            for entry in archive.infolist():
                findings.extend((label, reason) for reason in inspect_bytes(entry.filename.encode()))
                if not entry.is_dir():
                    findings.extend((label, reason) for reason in inspect_bytes(archive.read(entry)))
    return findings


def source_files(root):
    for path in sorted(root.rglob('*')):
        relative = path.relative_to(root)
        if any(part in EXCLUDED for part in relative.parts):
            continue
        if path.is_file():
            yield path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--package', action='store_true', help='Create a source ZIP after a successful scan')
    args = parser.parse_args()
    sources = list(source_files(ROOT))
    artifacts = sorted((ROOT / 'build' / 'libs').glob('*.jar'))
    findings = []
    machine_user = getpass.getuser()
    user_pattern = None
    if len(machine_user) >= 3 and machine_user.lower() not in {'root', 'runner', 'system', 'user', 'codex'}:
        user_pattern = re.compile(rb'(?i)(?<![A-Za-z0-9])' + re.escape(machine_user.encode()) + rb'(?![A-Za-z0-9])')
    for path in sources + artifacts:
        label = path.relative_to(ROOT).as_posix()
        if path.is_symlink():
            findings.append((label, 'symbolic link must be reviewed before packaging'))
            continue
        findings.extend(inspect_file(path, label))
        if user_pattern and user_pattern.search(path.read_bytes()):
            findings.append((label, 'possible machine username'))
    for label, reason in sorted(set(findings)):
        print(f'{label}: {reason}')
    print(f'Checked {len(sources)} source files and {len(artifacts)} plugin JARs; {len(set(findings))} findings.')
    if findings:
        return 1
    if args.package:
        target = ROOT / 'build' / 'distributions' / 'bank-archaeologist-source.zip'
        target.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as archive:
            for path in sources:
                archive.write(path, 'bank-archaeologist/' + path.relative_to(ROOT).as_posix())
        if inspect_file(target):
            print('Packaged source failed its archive scan; do not share it.')
            return 1
        print('Created build/distributions/bank-archaeologist-source.zip')
    return 0


if __name__ == '__main__':
    sys.exit(main())
