import struct, sys, json

def read_wav(path):
    data = open(path,'rb').read()
    assert data[:4] == b'RIFF'
    pos = 12
    fmt = None
    while pos < len(data):
        cid = data[pos:pos+4]; size = struct.unpack('<I', data[pos+4:pos+8])[0]
        body = data[pos+8:pos+8+size]
        if cid == b'fmt ':
            fmt = struct.unpack('<HHIIHH', body[:16])
        elif cid == b'data':
            n = size // 2
            return list(struct.unpack('<%dh' % n, body[:n*2])), fmt
        pos += 8 + size + (size & 1)
    raise SystemExit('no data')

ref, fmt = read_wav(sys.argv[1])
mode = sys.argv[2]
if mode == 'l16':
    raw = open(sys.argv[3],'rb').read()
    n = len(raw)//2
    got = list(struct.unpack('>%dh' % n, raw[:n*2]))
else:
    raw = open(sys.argv[3],'rb').read()
    n = len(raw)//2
    got = list(struct.unpack('<%dh' % n, raw[:n*2]))

limit = min(len(ref), len(got))
bad = 0
first_bad = -1
for i in range(limit):
    if ref[i] != got[i]:
        bad += 1
        if first_bad < 0: first_bad = i
tail = got[limit:]
tail_nonzero = sum(1 for v in tail if v != 0)
print(json.dumps({
  'ref_samples': len(ref), 'got_samples': len(got),
  'compared': limit, 'mismatch': bad, 'first_bad_index': first_bad,
  'tail_samples': len(tail), 'tail_nonzero': tail_nonzero,
  'max_abs_diff': max((abs(ref[i]-got[i]) for i in range(limit)), default=0)
}, indent=2))
