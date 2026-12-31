#!/usr/bin/env python3
"""Stops personal data from getting into the repository.

    python3 tools/check_private.py            # what is staged for the next commit (pre-commit hook)
    python3 tools/check_private.py --all      # every file in the repository (CI)
    python3 tools/check_private.py --message FILE   # a commit message (commit-msg hook)

Turn the hooks on once per clone:  git config core.hooksPath .githooks

It refuses:
- key and secret files (keystores, signing.properties, local.properties, .env, private keys)
- API keys and tokens (GitHub, Anthropic, OpenAI, Google, AWS, Slack, GitLab)
- email addresses other than noreply and example addresses
- phone numbers written with a country code
- pictures with EXIF data (camera, GPS position)
- words of the owner's private identity. They are never in the repository: put them, or the first 24 hex
  digits of their sha256, one per line in .git/info/private-words (never committed). CI reads the same lines
  from the PRIVATE_WORDS secret.
- a commit author or committer whose email is not a noreply address

A line that really must contain something it refuses can end with the marker `private-ok`.
"""
import hashlib
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(subprocess.check_output(["git", "rev-parse", "--show-toplevel"], text=True).strip())

BLOCKED_FILES = re.compile(
    r"(^|/)(signing\.properties|local\.properties|\.env(\..*)?|google-services\.json|id_rsa|id_ed25519)$"
    r"|\.(keystore|jks|p12|pfx|pem|key|der|apk|aab)$",
    re.I,
)
SECRETS = [
    (re.compile(r"-----BEGIN (RSA |EC |DSA |OPENSSH |ENCRYPTED |PGP )?PRIVATE KEY"), "private key"),
    (re.compile(r"\bgh[pousr]_[A-Za-z0-9]{30,}|\bgithub_pat_[A-Za-z0-9_]{30,}"), "GitHub token"),
    (re.compile(r"\bsk-ant-[A-Za-z0-9_-]{20,}"), "Anthropic key"),
    (re.compile(r"\bsk-(proj-)?[A-Za-z0-9_-]{32,}"), "OpenAI key"),
    (re.compile(r"\bAIza[0-9A-Za-z_-]{35}\b"), "Google API key"),
    (re.compile(r"\b(AKIA|ASIA)[0-9A-Z]{16}\b"), "AWS key"),
    (re.compile(r"\bxox[abposr]-[A-Za-z0-9-]{10,}"), "Slack token"),
    (re.compile(r"\bglpat-[A-Za-z0-9_-]{20,}"), "GitLab token"),
    (re.compile(r"(?i)\b(store|key)_?Password\s*[=:]\s*[\"']?[^\s\"'$({]+[\"']?\s*$"), "signing password"),
]
EMAIL = re.compile(r"\b([A-Za-z0-9._%+-]+)@([a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,})\b")
OK_EMAIL_DOMAINS = ("example.com", "example.org", "example.net", "users.noreply.github.com")
# Addresses the owner made public on purpose (the donation address in the README).
OK_EMAILS = ("kinattic.fitness@gmail.com",)
OK_EMAIL_FILES = re.compile(r"(^|/)(LICENSE[^/]*|license-texts\.md|NOTICE[^/]*)$")
PHONE = re.compile(r"(?<![\w.])\+\d{1,3}[ ./-]?\(?\d{2,4}\)?[ ./-]?\d{3,4}[ ./-]?\d{2,5}\b")
WORD = re.compile(r"[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]+|[a-z0-9]+")
IMAGES = re.compile(r"\.(jpe?g|png|webp|heic|tiff?)$", re.I)
ALLOW = "private-ok"


def private_hashes():
    lines = []
    extra = ROOT / ".git" / "info" / "private-words"
    if extra.exists():
        lines += extra.read_text(encoding="utf-8").splitlines()
    lines += os.environ.get("PRIVATE_WORDS", "").split()
    words = set()
    for w in lines:
        w = w.strip().lower()
        if w and not w.startswith("#"):
            words.add(w if re.fullmatch(r"[0-9a-f]{24}", w) else digest(w))
    if not words:
        print("check_private: no private words set (.git/info/private-words or PRIVATE_WORDS), skipping that part",
              file=sys.stderr)
    return words


def digest(word):
    return hashlib.sha256(word.encode()).hexdigest()[:24]


def check_text(path, lineno, line, hashes, problems):
    if ALLOW in line:
        return
    where = f"{path}:{lineno}" if lineno else path
    for rx, what in SECRETS:
        if rx.search(line):
            problems.append(f"{where}: {what}")
    if not OK_EMAIL_FILES.search(path):
        for m in EMAIL.finditer(line):
            local, domain = m.group(1), m.group(2)
            if f"{local}@{domain}".lower() in OK_EMAILS or local == "this" or "noreply" in local.lower() or domain.endswith(OK_EMAIL_DOMAINS):
                continue
            problems.append(f"{where}: email address {local[:2]}…@{domain}")
        if PHONE.search(line):
            problems.append(f"{where}: phone number")
    low = line.lower()
    words = set(WORD.findall(low))
    for w in list(words):  # also the parts of an address or a dotted name
        words.update(p for p in re.split(r"[@._%+-]", w) if p)
    if any(digest(w) in hashes for w in words):
        problems.append(f"{where}: a private word of the owner (see .git/info/private-words)")


def check_image(path, data, problems):
    if b"Exif\x00\x00" in data[:65536] or b"eXIf" in data[:65536]:
        problems.append(f"{path}: picture carries EXIF data (camera, maybe GPS): strip it first")


def staged():
    names = subprocess.check_output(
        ["git", "diff", "--cached", "--name-only", "--diff-filter=ACMR", "-z"], cwd=ROOT, text=True
    ).split("\0")
    return [n for n in names if n]


def tracked():
    return [n for n in subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT, text=True).split("\0") if n]


def added_lines(path):
    diff = subprocess.check_output(
        ["git", "diff", "--cached", "-U0", "--no-color", "--", path], cwd=ROOT, text=True, errors="replace"
    )
    lineno = 0
    for line in diff.splitlines():
        if line.startswith("@@"):
            m = re.search(r"\+(\d+)", line)
            lineno = int(m.group(1)) if m else 0
        elif line.startswith("+") and not line.startswith("+++"):
            yield lineno, line[1:]
            lineno += 1


def blob(path, from_index):
    if from_index:
        return subprocess.check_output(["git", "show", f":{path}"], cwd=ROOT)
    return (ROOT / path).read_bytes()


def check_identity(problems):
    for var in ("GIT_AUTHOR_IDENT", "GIT_COMMITTER_IDENT"):
        ident = subprocess.run(["git", "var", var], cwd=ROOT, text=True, capture_output=True).stdout
        m = re.search(r"<([^>]*)>", ident)
        email = m.group(1) if m else ""
        if "noreply" not in email.lower():
            problems.append(
                f"{var.split('_')[1].lower()} email is not a noreply address: "
                "git config user.email <id>+<name>@users.noreply.github.com"
            )


def main(argv):
    hashes = private_hashes()
    problems = []
    if argv[:1] == ["--message"]:
        for i, line in enumerate(Path(argv[1]).read_text(encoding="utf-8").splitlines(), 1):
            if not line.startswith("#"):
                check_text("commit message", i, line, hashes, problems)
    else:
        everything = argv[:1] == ["--all"]
        if not everything:
            check_identity(problems)
        for path in tracked() if everything else staged():
            if path == "tools/check_private.py":
                continue
            if BLOCKED_FILES.search(path):
                problems.append(f"{path}: key, secret or build file that never goes into the repository")
                continue
            data = blob(path, not everything)
            if IMAGES.search(path):
                check_image(path, data, problems)
            if b"\0" in data[:8000]:
                continue
            check_text(path, 0, path, hashes, problems)
            if everything:
                for i, line in enumerate(data.decode("utf-8", "replace").splitlines(), 1):
                    check_text(path, i, line, hashes, problems)
            else:
                for i, line in added_lines(path):
                    check_text(path, i, line, hashes, problems)
    if problems:
        print("Personal data or secrets found, nothing was committed:", file=sys.stderr)
        for p in problems:
            print("  " + p, file=sys.stderr)
        print(f"If a line is fine, end it with the marker '{ALLOW}'.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
