"""Read Android 9/12 baseline profile headers and check them against the signed APK's DEX."""
from struct import unpack_from
from zlib import decompress


def validate(archive):
    p = archive.read("assets/dexopt/baseline.prof")
    assert p[:8] == b"pro\x00010\x00"
    count, length, packed = unpack_from("<BII",p,8)
    data = decompress(p[17:])
    assert len(p) - 17 == packed and len(data) == length
    entries = {}
    offset = 0
    for i in range(count):
        length, _, _, checksum, methods = unpack_from("<HHIII",data,offset)
        offset += 16
        name = data[offset:offset+length].decode()
        offset += length
        dex = archive.read(name)
        assert archive.getinfo(name).CRC == checksum and methods == unpack_from("<I",dex,88)[0]
        entries[name] = (checksum,unpack_from("<I",dex,64)[0],methods)

    art = archive.read("assets/art-profile/baseline.prof")
    assert art[:8] == b"pro\x00015\x00"
    sections, = unpack_from("<I",art,8)
    for i in range(sections):
        kind, start, size, inflated = unpack_from("<IIII",art,12+16*i)
        block = art[start:start+size]
        assert len(block) == size
        if inflated:
            block = decompress(block)
            assert len(block) == inflated
        if kind != 0: continue
        art_count, = unpack_from("<H",block)
        assert art_count == count
        offset = 2
        found = set()
        for j in range(count):
            crc, types, methods, key_len = unpack_from("<IIIH",block,offset)
            offset += 14
            key = block[offset:offset+key_len].decode()
            offset += key_len
            name = key.split("!")[-1] if "!" in key else "classes.dex"
            assert entries[name] == (crc,types,methods)
            found.add(name)
        assert found == set(entries) and offset == len(block)
        break
    else:
        raise AssertionError("Android 12 profile lacks DEX section")
    meta = archive.read("assets/dexopt/baseline.profm")
    assert meta[:8] == b"prm\x00002\x00"
    meta_count, size, packed = unpack_from("<HII",meta,8)
    data = decompress(meta[18:])
    assert meta_count == count and len(meta)-18 == packed and len(data) == size
    offset = 0
    for i in range(meta_count):
        profile_index, name_len = unpack_from("<HH",data,offset)
        offset += 4
        key = data[offset:offset+name_len].decode()
        offset += name_len
        types, classes = unpack_from("<IH",data,offset)
        offset += 6 + classes*2
        name = key.split("!")[-1] if "!" in key else ("classes.dex" if key.endswith(".apk") else key)
        assert profile_index == i and entries[name][1] == types
    assert offset == len(data)
    return count
