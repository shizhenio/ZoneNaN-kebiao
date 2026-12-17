"""Select an available iPhone running the newest installed iOS simulator runtime."""
import json
import re
import sys

choices = []
for runtime, phones in json.load(sys.stdin)["devices"].items():
    ver = re.search(r"\.iOS-(\d+)-(\d+)", runtime)
    if not ver or int(ver[1]) < 17:
        continue
    for phone in phones:
        name = phone["name"]
        if name.startswith("iPhone") and phone.get("isAvailable", False):
            priority = (int(ver[1]),int(ver[2]),name in {"iPhone 17","iPhone 16"},name)
            choices.append((priority,phone["deviceTypeIdentifier"],runtime))
if not choices:
    raise SystemExit("An installed iPhone Simulator runtime for iOS 17+ is required.")
order, device_type, runtime = max(choices)
print(order[-1], "iOS", order[0], order[1], file=sys.stderr)
print(device_type, runtime)
