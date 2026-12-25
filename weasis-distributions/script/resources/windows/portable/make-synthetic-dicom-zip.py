"""Writes a ZIP with one tiny synthetic DICOM file (no patient data) to the path given as argument."""
import struct
import sys
import zipfile


def element(group, elem, vr, value):
    if vr in ("OB", "OW"):
        return struct.pack("<HH2sHI", group, elem, vr.encode(), 0, len(value)) + value
    if len(value) % 2:
        value += b"\x00" if vr == "UI" else b" "
    return struct.pack("<HH2sH", group, elem, vr.encode(), len(value)) + value


def us(value):
    return struct.pack("<H", value)


SOP_CLASS = b"1.2.840.10008.5.1.4.1.1.7"  # Secondary Capture Image Storage
SOP_INSTANCE = b"1.2.826.0.1.3680043.8.498.1000.1"
meta_body = b"".join(
    [
        element(2, 1, "OB", b"\x00\x01"),
        element(2, 2, "UI", SOP_CLASS),
        element(2, 3, "UI", SOP_INSTANCE),
        element(2, 0x10, "UI", b"1.2.840.10008.1.2.1"),
        element(2, 0x12, "UI", b"1.2.826.0.1.3680043.8.498.1"),
    ]
)
meta = element(2, 0, "UL", struct.pack("<I", len(meta_body))) + meta_body
dataset = b"".join(
    [
        element(8, 0x16, "UI", SOP_CLASS),
        element(8, 0x18, "UI", SOP_INSTANCE),
        element(8, 0x60, "CS", b"OT"),
        element(0x10, 0x10, "PN", b"SYNTHETIC^TEST"),
        element(0x10, 0x20, "LO", b"SYN001"),
        element(0x20, 0x0D, "UI", b"1.2.826.0.1.3680043.8.498.1000.2"),
        element(0x20, 0x0E, "UI", b"1.2.826.0.1.3680043.8.498.1000.3"),
        element(0x28, 2, "US", us(1)),
        element(0x28, 4, "CS", b"MONOCHROME2"),
        element(0x28, 0x10, "US", us(8)),
        element(0x28, 0x11, "US", us(8)),
        element(0x28, 0x100, "US", us(8)),
        element(0x28, 0x101, "US", us(8)),
        element(0x28, 0x102, "US", us(7)),
        element(0x28, 0x103, "US", us(0)),
        element(0x7FE0, 0x10, "OB", bytes(range(64))),
    ]
)
with zipfile.ZipFile(sys.argv[1], "w") as z:
    z.writestr("synthetic/image1.dcm", b"\x00" * 128 + b"DICM" + meta + dataset)
