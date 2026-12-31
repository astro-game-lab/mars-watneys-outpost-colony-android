"""Prove the signed package has the exact unsigned CI APK payload."""
import hashlib
import sys
import zipfile


def payload(path):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        if len(names) != len(set(names)):
            raise ValueError("duplicate ZIP entries")
        # APK Signature Scheme v2/v3 uses a signing block, not ZIP entries.
        # The min SDK is 28: insist on identical entry contents.
        return {entry.filename: hashlib.sha256(apk.read(entry)).hexdigest()
                for entry in apk.infolist()}


if __name__ == "__main__":
    if payload(sys.argv[1]) != payload(sys.argv[2]):
        raise ValueError("signed APK does not match qualified CI payload")
    print("Qualified APK payload verified")
