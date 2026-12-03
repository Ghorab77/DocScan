"""Pick Firebase Test Lab devices that exist today.

Reads `gcloud firebase test android models list --format=json` on stdin and prints
--device arguments, one per line, for the requested set:

  instrumentation  virtual phone (newest Android, en + ar), virtual phone (oldest
                   Android the app supports, en), virtual tablet (ar), and two
                   real phones from different makers (one en, one ar)
  robo             virtual phone (ar) and one real phone (en)

Only ARM devices are used: the APK ships ARM code only.
"""
import json
import sys

MIN_SDK, MAX_SDK = 26, 35


def versions(m):
    out = []
    for v in m.get("supportedVersionIds", []):
        try:
            n = int(v)
        except ValueError:
            continue
        if MIN_SDK <= n <= MAX_SDK:
            out.append(n)
    return sorted(out)


def arm(m):
    abis = m.get("supportedAbis") or []
    return any(a.startswith("arm") for a in abis) or m.get("id", "").endswith(".arm")


def usable(m):
    tags = " ".join(m.get("tags") or [])
    return arm(m) and versions(m) and "deprecated" not in tags


def device(m, version, locale):
    return f"model={m['id']},version={version},locale={locale},orientation=portrait"


def main():
    kind = sys.argv[1] if len(sys.argv) > 1 else "instrumentation"
    models = [m for m in json.load(sys.stdin) if usable(m)]
    virtual = {m["id"]: m for m in models if m.get("form") in ("VIRTUAL", "EMULATOR")}
    physical = [m for m in models if m.get("form") == "PHYSICAL"]

    def pick_virtual(names):
        for n in names:
            if n in virtual:
                return virtual[n]
        phones = [m for m in virtual.values() if "tablet" not in (m.get("name", "") + m["id"]).lower()]
        return max(phones, key=lambda m: versions(m)[-1]) if phones else None

    phone = pick_virtual(["MediumPhone.arm", "SmallPhone.arm"])
    small = pick_virtual(["SmallPhone.arm", "MediumPhone.arm"])
    tablet = virtual.get("MediumTablet.arm")

    # Real phones: newest Android first, different makers, Google and Samsung preferred.
    def rank(m):
        maker = (m.get("manufacturer") or "").lower()
        return (versions(m)[-1], maker in ("google", "samsung"))
    physical.sort(key=rank, reverse=True)
    real, makers = [], set()
    for m in physical:
        maker = (m.get("manufacturer") or "").lower()
        if maker not in makers:
            real.append(m)
            makers.add(maker)
        if len(real) == 2:
            break

    out = []
    if kind == "instrumentation":
        if phone:
            out += [device(phone, versions(phone)[-1], "en"), device(phone, versions(phone)[-1], "ar")]
        if small:
            out.append(device(small, versions(small)[0], "en"))
        if tablet:
            out.append(device(tablet, versions(tablet)[-1], "ar"))
        for m, locale in zip(real, ["en", "ar"]):
            out.append(device(m, versions(m)[-1], locale))
    else:
        if phone:
            out.append(device(phone, versions(phone)[-1], "ar"))
        if real:
            out.append(device(real[0], versions(real[0])[-1], "en"))

    if not out:
        sys.exit("No usable Test Lab devices found")
    for d in dict.fromkeys(out):
        print(d)


if __name__ == "__main__":
    main()
