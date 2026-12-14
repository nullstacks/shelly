"""Run with Python 3 and libicu on Linux. Host JVM regex syntax differs from Android."""
import ctypes as c
import ctypes.util
import pathlib
import re

def symbol(lib, func):
    path = c.util.find_library(lib)
    if not path:
        raise RuntimeError("Install ICU to run this test")
    handle = c.CDLL(path)
    version = re.search(r"\.so\.(\d+)", path)
    return getattr(handle, func + ("_" + version[1] if version else ""))

open_regex = symbol("icui18n", "uregex_openC")
open_regex.restype = c.c_void_p
close_regex = symbol("icui18n", "uregex_close")
error_name = symbol("icuuc", "u_errorName")
error_name.restype = c.c_char_p

def validate(pattern):
    code = c.c_int32(0)
    result = open_regex(pattern.encode(), 0, None, c.byref(code))
    if result:
        close_regex(c.c_void_p(result))
    if code.value > 0:
        raise ValueError(f"{error_name(code).decode()} for {pattern!r}")

source = pathlib.Path(__file__).resolve().parents[1] / "main/java"
checked = 0
for path in source.rglob("*.kt"):
    # Literal Kotlin patterns used in the app, including raw strings.
    for raw, escaped in re.findall(r'Regex\(\s*(?:"""(.*?)"""|"((?:[^"\\]|\\.)*)")', path.read_text(), re.S):
        try:
            validate(raw or escaped.replace(r"\\", "\\"))
        except ValueError as error:
            raise AssertionError(f"{path.name} {error}") from error
        checked += 1
assert checked > 0
print(f"ICU accepted {checked} literal Kotlin regex patterns")

# Optionally check the actual command template string retained by R8. This
# catches APK/source mix-ups without relying on the original class names.
if __name__ == "__main__":
    import sys
    import zipfile

    for apk in sys.argv[1:]:
        with zipfile.ZipFile(apk) as archive:
            prefix = rb"\{\{([a-zA-Z_][a-zA-Z_0-9]*)"
            found = 0
            for entry in archive.namelist():
                if not re.fullmatch(r"classes\d*\.dex", entry):
                    continue
                data = archive.read(entry)
                start = data.find(prefix)
                while start >= 0:
                    pattern = data[start:data.index(b"\0", start)].decode("ascii")
                    validate(pattern)
                    found += 1
                    start = data.find(prefix, start + 1)
            if not found:
                raise AssertionError("Could not locate the command template pattern in DEX")
            print(f"ICU accepted the template in {apk}")
