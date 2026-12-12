"""Offline candidate wire tests. No Android, network, or vendor execution.
Run: python test_native_timer_wire.py [--vendor-dir PATH]
Dependency: protobuf (verified with 6.33.6). Research only, not app code.
"""
import argparse
import hashlib
import pathlib
import struct
import unittest
import zipfile
from google.protobuf import descriptor_pb2 as dp, descriptor_pool, message_factory
from google.protobuf.message import DecodeError

ACTION = 'timer.CREATE_TIMER'
KEY = 'timer_params'
TYPE = 'assistant.api.params.TimerParams'
NOW = 1700000000000
DURATION = 120000
DEADLINE = NOW + DURATION
IDENT = 'offline-1'
LABEL = 'Offline'
VENDOR = None

# Hand encoder, independent of the descriptor-based reference below.
def v(n):
    if not 0 <= n < 2**64:
        raise ValueError('uint64')
    out = bytearray()
    while n >= 128:
        out.append((n & 127) | 128)
        n >>= 7
    return bytes(out + bytes([n]))


def i(n, value):
    return v(n * 8) + v(value)


def b(n, value):
    if isinstance(value, str):
        value = value.encode('utf-8')
    return v(n * 8 + 2) + v(len(value)) + value


def timer(ident=IDENT, duration=DURATION, deadline=DEADLINE, label=LABEL):
    return b(1, ident) + i(2, 1) + i(3, duration) + i(5, deadline) + b(6, label)


def envelope(params, action=ACTION, key=KEY, typ=TYPE, request_id=42):
    entry = b(1, key) + b(2, b(1, typ) + b(2, params))
    return b(1, i(1, request_id)) + b(4, b(1, b(1, action) + b(2, b(1, entry))))


# Partial, independently specified reference schema, NOT vendor .proto files.
# Types: int64=3, int32=5, string=9, message=11, bytes=12.
def schema():
    fd = dp.FileDescriptorProto(name='offline_candidate.proto', package='offline', syntax='proto2')
    def add(name, fields, oneof=None):
        m = fd.message_type.add(name=name)
        if oneof:
            m.oneof_decl.add(name=oneof)
        for fname, num, typ, repeated, target in fields:
            f = m.field.add(name=fname, number=num, type=typ, label=3 if repeated else 1)
            if target:
                f.type_name = '.offline.' + target
            if oneof and num in (4, 5):
                f.oneof_index = 0
    add('Header', [('id',1,3,False,None)])
    add('Timer', [('id',1,9,False,None),('state',2,5,False,None),('duration',3,3,False,None),('remaining',4,3,False,None),('deadline',5,3,False,None),('label',6,9,False,None)], 'time')
    add('Params', [('timers',1,11,True,'Timer')])
    add('Typed', [('type',1,9,False,None),('payload',2,12,False,None)])
    add('Entry', [('key',1,9,False,None),('value',2,11,False,'Typed')])
    add('Args', [('entries',1,11,True,'Entry')])
    add('Action', [('name',1,9,False,None),('args',2,11,False,'Args')])
    add('Execute', [('action',1,11,False,'Action')])
    add('Display', [('header',1,12,False,None),('execute',4,11,False,'Execute')])
    add('Result', [('header',1,12,False,None),('status',2,5,False,None)])
    add('Event', [('result',4,11,False,'Result')])
    pool = descriptor_pool.DescriptorPool()
    pool.Add(fd)
    return {m.name: message_factory.GetMessageClass(pool.FindMessageTypeByName('offline.'+m.name)) for m in fd.message_type}


C = schema()


def parse(name, data):
    return C[name].FromString(data)


def reference(ident=IDENT, duration=DURATION, deadline=DEADLINE, label=LABEL):
    p = C['Params']()
    p.timers.add(id=ident, state=1, duration=duration, deadline=deadline, label=label)
    d = C['Display'](header=C['Header'](id=42).SerializeToString())
    d.execute.action.name = ACTION
    e = d.execute.action.args.entries.add(key=KEY)
    e.value.type = TYPE
    e.value.payload = p.SerializeToString(deterministic=True)
    return d.SerializeToString(deterministic=True)


def validate(data):
    """Strict policy for OUR canonical single-running-timer fixture only.
    Not a model of every input accepted by the vendor. Reject duplicates,
    unknowns, noncanonical order, and ambiguous oneofs by byte comparison.
    """
    d = parse('Display', data)
    h = parse('Header', d.header)
    a = d.execute.action
    if not h.HasField('id') or h.id <= 0 or a.name != ACTION or len(a.args.entries) != 1:
        raise ValueError('envelope')
    e = a.args.entries[0]
    if e.key != KEY or e.value.type != TYPE:
        raise ValueError('typed argument')
    p = parse('Params', e.value.payload)
    if len(p.timers) != 1:
        raise ValueError('single event')
    t = p.timers[0]
    if not t.id or t.state != 1 or t.WhichOneof('time') != 'deadline':
        raise ValueError('running event')
    if not 1000 <= t.duration <= 2147483000 or t.duration % 1000:
        raise ValueError('duration')
    if t.deadline != NOW + t.duration:
        raise ValueError('fixture clock')
    expected = envelope(b(1, timer(t.id, t.duration, t.deadline, t.label)), request_id=h.id)
    if expected != data:
        raise ValueError('noncanonical fixture')
    return t


def correlated_ack(data, expected_id):
    e = parse('Event', data)
    if not e.HasField('result') or not e.result.HasField('header'):
        return False
    h = parse('Header', e.result.header)
    return h.HasField('id') and h.id == expected_id


# Literal test vector frozen independently of the hand encoder.
GOLDEN = bytes.fromhex('0a02082a22710a6f0a1274696d65722e4352454154455f54494d455212590a570a0c74696d65725f706172616d7312470a20617373697374616e742e6170692e706172616d732e54696d6572506172616d7312230a210a096f66666c696e652d31100118c0a90728c0f99cffbc3132074f66666c696e65')


class WireTests(unittest.TestCase):
    def test_roundtrip(self):
        wire = envelope(b(1, timer()))
        self.assertEqual(wire, reference())
        self.assertEqual(wire, GOLDEN)
        t = validate(wire)
        self.assertEqual((t.id, t.duration, t.deadline, t.label), (IDENT, DURATION, DEADLINE, LABEL))

    def test_unicode_and_multibyte_lengths(self):
        label = 'Tè ☕' * 40
        self.assertEqual(envelope(b(1, timer(label=label))), reference(label=label))
        self.assertEqual(validate(reference(label=label)).label, label)

    def test_reject_bad_envelopes(self):
        p = b(1, timer())
        good = envelope(p)
        for data in (envelope(p, action='text.QUERY'), envelope(p, key='bad'), envelope(p, typ='bad'), envelope(p, request_id=0), good + b(23,b''), good + b(1,i(1,43)), b(1,i(1,42)) + b(5,b''), good[:-1], b'\x22\xff'):
            with self.subTest(data=data.hex()), self.assertRaises((ValueError, DecodeError)):
                validate(data)

    def test_reject_bad_timers(self):
        prefix = b(1,IDENT)+i(2,1)+i(3,DURATION)
        for raw in (b'', i(3,DURATION)+i(5,DEADLINE), prefix, prefix+i(4,DURATION), prefix+i(4,1)+i(5,DEADLINE)+b(6,LABEL), timer()+i(3,DURATION), timer()+b(7,b'x'), timer(ident=''), timer(duration=0), timer(duration=999), timer(duration=1500), timer(duration=2147484000,deadline=NOW+2147484000), timer(deadline=NOW), b(1,IDENT)+i(2,1)+b(3,b'x')+i(5,DEADLINE)):
            with self.subTest(raw=raw.hex()), self.assertRaises((ValueError, DecodeError)):
                validate(envelope(b(1,raw)))
        for p in (b'', b(1,timer())*2):
            with self.assertRaises(ValueError):
                validate(envelope(p))

    def test_bounds_and_oneof_reference(self):
        d = 2147483000
        self.assertEqual(validate(reference(duration=d,deadline=NOW+d)).duration,d)
        t = parse('Timer', i(4,75000)+i(5,DEADLINE))
        self.assertEqual(t.WhichOneof('time'),'deadline')
        self.assertFalse(t.HasField('remaining'))
        self.assertEqual(parse('Timer',i(2,2)+i(4,75000)).remaining,75000)
        self.assertEqual(2147483*1000 <= 2**31-1 < 2147484*1000, True)

    def test_ack_is_correlation_not_creation(self):
        ack = b(4,b(1,i(1,42))+i(2,1))
        ref = C['Event'](result=C['Result'](header=C['Header'](id=42).SerializeToString(),status=1))
        self.assertEqual(ack,ref.SerializeToString())
        self.assertTrue(correlated_ack(ack,42))
        self.assertFalse(correlated_ack(ack,43))
        self.assertFalse(correlated_ack(b(4,i(2,1)),42))
        # Same ack regardless of whether a timer exists: no creation oracle.
        self.assertFalse('timers' in ref.result.DESCRIPTOR.fields_by_name)


class VendorAnchors(unittest.TestCase):
    def setUp(self):
        if VENDOR is None:
            self.skipTest('pass --vendor-dir to verify original binary anchors')

    def load(self, names, digest):
        path = next((VENDOR / n for n in names if (VENDOR / n).is_file()), None)
        self.assertIsNotNone(path, names)
        data = path.read_bytes()
        self.assertEqual(hashlib.sha256(data).hexdigest(), digest)
        return data

    def test_native_tags_and_validator(self):
        elf = self.load(['libassistant(1).so','libassistant.so'], '3ea4247230041adacb8500367a3987af9059cfca2d78763b19d2d77b2b0a7f18')
        self.assertEqual(elf[:6], b'\x7fELF\x01\x01')
        phoff = struct.unpack_from('<I',elf,28)[0]
        ents, count = struct.unpack_from('<HH',elf,42)
        def at(va,n):
            for j in range(count):
                typ,off,base,_,filesz,_,_,_ = struct.unpack_from('<8I',elf,phoff+j*ents)
                if typ == 1 and base <= va and va+n <= base+filesz:
                    return elf[off+va-base:off+va-base+n]
            self.fail(f'unmapped VA {va:x}')
        for va, tag in [(0xad2202,10),(0xad2210,16),(0xad223e,24),(0xad2254,32),(0xad226a,40),(0xad2288,50),(0xabe320,34)]:
            with self.subTest(va=hex(va)):
                self.assertEqual(at(va,2),bytes([tag,0x28]))
        self.assertEqual(at(0x5c7034,30).hex(),'816801f0810181291cbf00207047806c40f001000538b0fa80f040097047')
        for va, name in [(0x19246e,TYPE),(0x3d173c,KEY),(0x3d1760,ACTION)]:
            expected = name.encode()+b'\0'
            self.assertEqual(at(va,len(expected)),expected)

    def test_launcher_raw_message_info(self):
        import io
        apk = self.load(['assistant-launcher(1).apk','assistant-launcher.apk'], '1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21')
        with zipfile.ZipFile(io.BytesIO(apk)) as z:
            dex = z.read('classes.dex')
        count, off = struct.unpack_from('<II',dex,0x38)
        # Actual const-string instructions in the audited code_items.
        cases = [(0x12caf0,0x1da,[1,28,1,1,1,29,28,0,0,3,1,0x100a,0,2,0x103c,0,3,0x103c,0,4,0x103c,0]),
                 (0x1299e4,0x82,[1,1,0,1,1,1,1,0,0,0,1,0x1009,0]),
                 (0x111578,0x8c,[1,2,0,1,1,2,2,0,0,0,1,0x1008,0,2,0x1009,2]),
                 (0x110ec8,0x82,[1,1,0,0,1,1,1,0,1,0,1,27]),
                 (0x1129bc,0x8c,[1,2,0,1,1,2,2,0,0,0,1,0x1008,0,2,0x1009,1]),
                 (0x112880,0x8c,[1,2,0,1,1,2,2,0,0,0,1,0x1008,0,2,0x100a,1])]
        for addr, insn, expected in cases:
            with self.subTest(code_item=hex(addr)):
                pos = addr+16+insn
                op = dex[pos]
                self.assertIn(op,(0x1a,0x1b))
                idx = struct.unpack_from('<H' if op==0x1a else '<I',dex,pos+2)[0]
                self.assertLess(idx,count)
                start = struct.unpack_from('<I',dex,off+4*idx)[0]
                while dex[start]&128:
                    start += 1
                start += 1
                info = dex[start:dex.index(0,start)].replace(b'\xc0\x80',b'\0').decode('utf-8')
                actual = [ord(c) for c in info]
                self.assertEqual(actual[:len(expected)],expected)
                if addr != 0x12caf0:
                    self.assertEqual(len(actual),len(expected))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(add_help=False)
    parser.add_argument('--vendor-dir',type=pathlib.Path)
    args, rest = parser.parse_known_args()
    VENDOR = args.vendor_dir
    unittest.main(argv=[__file__]+rest)
