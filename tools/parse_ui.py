#!/usr/bin/env python3
import re
import sys
from xml.etree import ElementTree as ET

path = sys.argv[1]
root = ET.parse(path).getroot()
for node in root.iter("node"):
    text = node.attrib.get("text", "").strip()
    desc = node.attrib.get("content-desc", "").strip()
    clickable = node.attrib.get("clickable", "")
    bounds = node.attrib.get("bounds", "")
    if text or desc:
        label = text or desc
        print(f"{label!r:40} clickable={clickable:5} {bounds}")
