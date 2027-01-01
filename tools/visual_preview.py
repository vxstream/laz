import struct, zlib

def read_png(path):
    data = open(path, 'rb').read(); pos = 8; compressed = b''
    while pos < len(data):
        n = struct.unpack('>I', data[pos:pos+4])[0]; kind = data[pos+4:pos+8]; body = data[pos+8:pos+8+n]; pos += n + 12
        if kind == b'IHDR': w, h, depth, color, _, _, interlace = struct.unpack('>IIBBBBB', body)
        elif kind == b'IDAT': compressed += body
    assert depth == 8 and interlace == 0
    channels = {0: 1, 2: 3, 4: 2, 6: 4}[color]; raw = zlib.decompress(compressed); stride = w * channels
    rows = []; previous = bytearray(stride); p = 0
    for _ in range(h):
        mode = raw[p]; p += 1; current = bytearray(raw[p:p+stride]); p += stride
        for x in range(stride):
            a = current[x-channels] if x >= channels else 0; b = previous[x]; c = previous[x-channels] if x >= channels else 0
            if mode == 1: current[x] = (current[x] + a) & 255
            elif mode == 2: current[x] = (current[x] + b) & 255
            elif mode == 3: current[x] = (current[x] + ((a+b)//2)) & 255
            elif mode == 4:
                q = a+b-c; pa = abs(q-a); pb = abs(q-b); pc = abs(q-c); predictor = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                current[x] = (current[x] + predictor) & 255
        rows.append(current); previous = current
    return w, h, channels, rows

chars = ' .:-=+*#%@'
def preview(label, image, crop, width, aspect=.5):
    w, h, channels, rows = image; x0, y0, x1, y1 = crop
    x1 = min(w, x1); y1 = min(h, y1); width = min(width, x1-x0); height = max(1, round((y1-y0)*width/(x1-x0)*aspect))
    print('VISUAL_PREVIEW', label, 'crop', crop, 'size', width, height)
    for oy in range(height):
        ya = y0 + oy*(y1-y0)//height; yb = max(ya+1, y0+(oy+1)*(y1-y0)//height); line = []
        for ox in range(width):
            xa = x0 + ox*(x1-x0)//width; xb = max(xa+1, x0+(ox+1)*(x1-x0)//width); total = 0; count = 0
            for y in range(ya, yb):
                row = rows[y]
                for x in range(xa, xb):
                    i = x*channels
                    total += (row[i]+row[i+1]+row[i+2])/3 if channels >= 3 else row[i]; count += 1
            line.append(chars[min(9, int(total/count)*10//256)])
        print(''.join(line))

def crop_png(image, crop, width, height):
    import base64
    w, h, channels, rows = image; x0, y0, x1, y1 = crop; pixels = bytearray()
    for oy in range(height):
        ya = y0 + oy*(y1-y0)//height; yb = max(ya+1, y0+(oy+1)*(y1-y0)//height)
        for ox in range(width):
            xa = x0 + ox*(x1-x0)//width; xb = max(xa+1, x0+(ox+1)*(x1-x0)//width)
            sums = [0, 0, 0]; count = 0
            for y in range(ya, yb):
                row = rows[y]
                for x in range(xa, xb):
                    i = x*channels
                    if channels >= 3:
                        sums[0] += row[i]; sums[1] += row[i+1]; sums[2] += row[i+2]
                    else:
                        sums[0] += row[i]; sums[1] += row[i]; sums[2] += row[i]
                    count += 1
            pixels.extend(max(0, min(255, round(v/count))) for v in sums)
    def chunk(kind, body):
        import struct, zlib
        return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind+body) & 0xffffffff)
    palette = bytes(v for i in range(256) for v in (i & 0xe0, (i & 0x1c) << 3, (i & 0x03) << 6))
    indices = bytearray()
    for i in range(0, len(pixels), 3):
        r, g, b = pixels[i:i+3]
        indices.append((r & 0xe0) | ((g & 0xe0) >> 3) | ((b & 0xc0) >> 6))
    raw = b''.join(b'\0' + indices[y*width:(y+1)*width] for y in range(height))
    png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 3, 0, 0, 0)) + chunk(b'PLTE', palette) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')
    return base64.b64encode(png).decode()

phone = read_png('/var/tmp/w/rob/out/servers.png')
print('EMOJI_B64=' + crop_png(phone, (20, 280, 240, 480), 64, 58))
print('PROVIDER_B64=' + crop_png(phone, (450, 80, phone[0], 280), 64, 34))
