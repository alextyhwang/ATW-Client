"""A made-up Minecraft server for this computer only, which breaks off in the ways real ones do.

    python scripts/tests/connect/server.py [--log FILE]

It listens on 127.0.0.1, each way on a port of its own:

    25601 silent    accepts the connection and never says anything
    25602 deaf      reads the handshake and the login start and never answers
    25603 key       asks for encryption, then nothing
    25604 login     login success, then nothing
    25605 slow      alive: a step every 20 s, then a proper goodbye after 80 s
    25606 closes    accepts and hangs up at once
    25607 late      reads for 25 s, then login success and a goodbye (what a cancelled attempt must never show)
    25611 world     1.8.9 only, as the rest from here: a small world, the player on its floor looking east
    25612 slowworld the same after 5 s
    25613 refuses   a goodbye instead of the login
    25614 kicks     the world, and a goodbye 0.1 s later
    25615 pack      the world, but before the place in it the question about a resource pack
    25616 limbo     a place in a world without a single chunk
    25617 placeless the chunks at once, the place in them after 1.5 s
    25618 sendson   the world, and two seconds later the wish to send the player on to 25611, as servers ask Lunar for it. The answer goes to the log
    25619 crowd     the world with 80 players in the list, 12 of them in front of the player (for the marks beside names)
    25620 hears     any version: login success, and then the log has what the game says about itself: its brand and channels
    25653 (UDP)     name lookups: _minecraft._tcp.slowsrv.* is never answered, everything else does not exist

An address that drops packets needs no server: 10.255.255.1. A name whose lookup hangs comes from SlowNames.java.
Every connection and how it ended goes to the log, so a test can see what the game left behind."""
import argparse, hashlib, io, json, re, socket, struct, sys, threading, time, uuid

HOST = '127.0.0.1'
WAYS = {25601: 'silent', 25602: 'deaf', 25603: 'key', 25604: 'login', 25605: 'slow', 25606: 'closes', 25607: 'late',
        25611: 'world', 25612: 'slowworld', 25613: 'refuses', 25614: 'kicks', 25615: 'pack', 25616: 'limbo', 25617: 'placeless', 25618: 'sendson', 25619: 'crowd', 25620: 'hears'}
NAMES = 25653
# A 1024 bit RSA key made for this file; the game only needs one it can read.
KEY = bytes.fromhex(
    '30819f300d06092a864886f70d010101050003818d0030818902818100d0fc93669ad3c0e8da3ad2b8cca85215fedb67'
    'ffdad289e392744b28d7f664704b5a44ee989ea4071dbad529744db8f82debc4032253b2aa40ab3f2623c94cb8089517'
    '1c28ed8770f92a88685d6ee9dfc27e5de94f48e6941536d13fc1d0b5fb5967d30ed974049397dd3d71aa3d0c4d9cb919'
    '4536458c17e02e35fdc99a09030203010001')


def varint(value):
    out = bytearray()
    while True:
        part = value & 0x7F
        value >>= 7
        out.append(part | (0x80 if value else 0))
        if not value:
            return bytes(out)


def text(value):
    raw = value.encode()
    return varint(len(raw)) + raw


def read_varint(stream):
    value = shift = 0
    while True:
        byte = stream.read(1)
        if not byte:
            raise EOFError
        value |= (byte[0] & 0x7F) << shift
        shift += 7
        if not byte[0] & 0x80:
            return value


def read_packet(stream):
    body = io.BytesIO(stream.read(read_varint(stream)))
    return read_varint(body), body


def packet(number, body=b''):
    whole = varint(number) + body
    return varint(len(whole)) + whole


def compressed(whole):
    """The same packet after 'set compression': an extra 0 says it is not compressed."""
    stream = io.BytesIO(whole)
    body = b'\0' + stream.read(read_varint(stream))
    return varint(len(body)) + body


def handshake(body):
    protocol = read_varint(body)
    host = body.read(read_varint(body)).decode()
    port, = struct.unpack('>H', body.read(2))
    return protocol, host, port, read_varint(body)


def encryption_request(protocol):
    if protocol >= 779:  # 26.4.1: a key for an exchange (X25519) and a salt
        return packet(1, bytes(8) + text('') + varint(44) + bytes.fromhex('302a300506032b656e032100') + b'\x09' + bytes(31) + b'\1')
    body = text('') + varint(len(KEY)) + KEY + varint(4) + b'\1\2\3\4'
    if protocol >= 766:  # 1.20.5: whether to ask the session server
        body += b'\1'
    return packet(1, body)


def login_success(protocol, name):
    who = uuid.uuid3(uuid.NAMESPACE_OID, name)
    if protocol < 735:  # before 1.16 the id is text
        return packet(2, text(str(who)) + text(name))
    body = who.bytes + text(name)
    if protocol >= 759:  # 1.19: signed properties
        body += varint(0)
    if 766 <= protocol < 768:  # 1.20.5 and 1.21.1 only: strict error handling
        body += b'\1'
    if protocol >= 776:  # 26.2: the id of this session
        body += uuid.uuid4().bytes
    if protocol >= 779:  # 26.4.1: options of the connection
        body += b'\0'
    return packet(2, body)


def goodbye(words):
    return packet(0, text(json.dumps({'text': words})))


def field(number, content):
    """One part of a protobuf message: text, bytes or yes."""
    if content is True:
        return varint(number << 3) + b'\1'
    raw = content.encode() if isinstance(content, str) else content
    return varint(number << 3 | 2) + varint(len(raw)) + raw


def apollo(kind, message):
    """What Lunar hears from servers, for 1.8.9: a message in its channel that says its own kind."""
    return packet(0x3F, text('lunar:apollo') + field(1, 'type.googleapis.com/lunarclient.apollo.' + kind) + field(2, message))


def apollo_on(module):
    return apollo('configurable.v1.OverrideConfigurableSettingsMessage', field(1, field(2, module) + field(3, True)))


def transfer(address):
    return apollo('transfer.v1.TransferRequest', field(1, uuid.uuid4().bytes) + field(2, address))


def joined():
    """What 1.8.9 needs before it shows a world: who one is in it, and where its middle is."""
    return packet(0x01, struct.pack('>iBbBB', 7, 2, 0, 0, 8) + text('flat') + b'\0') + packet(0x05, struct.pack('>Q', 72 << 26))


def placed():
    return packet(0x08, struct.pack('>dddffb', -37.5, 72, .5, -90, 0, 0))


def chunks(far=8):
    """A stone floor at 71 with a colored tower in every other chunk, the near ones first, some in each packet as real servers do."""
    around = sorted(((x, z) for x in range(-far - 3, far - 2) for z in range(-far, far + 1)), key=lambda at: (at[0] + 3) ** 2 + at[1] ** 2)
    out = []
    for begin in range(0, len(around), 10):
        heads = bodies = b''
        for x, z in around[begin:begin + 10]:
            floor = bytearray(8192)
            for i in range(256):
                struct.pack_into('<H', floor, 2 * (7 * 256 + i), 1 << 4)
                if (x + z) % 2 and i % 16 in (6, 7, 8, 9) and i // 16 in (6, 7, 8, 9):
                    for y in range(8, 14):
                        struct.pack_into('<H', floor, 2 * (y * 256 + i), 35 << 4 | (x * 5 + z * 3) & 15)
            heads += struct.pack('>iiH', x, z, 1 << 4)
            bodies += bytes(floor) + bytes(2048) + b'\xff' * 2048 + b'\1' * 256
        out.append(packet(0x26, b'\1' + varint(len(around[begin:begin + 10])) + heads + bodies))
    return out


def rival(number):
    """A made-up player's name and id. The id says version 4, as those of real accounts do; the test drivers count the same way."""
    name = f'Rival{number}'
    raw = bytearray(hashlib.md5(name.encode()).digest())
    raw[6], raw[8] = raw[6] & 0x0F | 0x40, raw[8] & 0x3F | 0x80
    return name, uuid.UUID(bytes=bytes(raw))


def players(count, near):
    everybody = [rival(number) for number in range(count)]
    listed = b''.join(who.bytes + text(name) + varint(0) + varint(0) + varint(20 + 30 * (number % 9)) + b'\0' for number, (name, who) in enumerate(everybody))
    out = packet(0x38, varint(0) + varint(count) + listed)
    for number, (_, who) in enumerate(everybody[:near]):
        x, z = -31 + number // 6 * 3, .5 + (number % 6 - 2.5) * 2.2
        out += packet(0x0C, varint(1000 + number) + who.bytes + struct.pack('>iiiBBh', int(x * 32), 72 * 32, int(z * 32), 64, 0, 0) + b'\x7f')
    return out


def farewell(words):
    return packet(0x40, text(json.dumps({'text': words})))


def status(stream, connection, protocol):
    read_packet(stream)
    answer = {'version': {'name': 'ATW test', 'protocol': protocol}, 'players': {'max': 1, 'online': 0}, 'description': {'text': 'Made-up server'}}
    connection.sendall(packet(0, text(json.dumps(answer))))
    number, body = read_packet(stream)
    connection.sendall(packet(1, body.read(8)))


class Server:
    def __init__(self, log=print):
        self.log, self.count, self.lock, self.start = log, 0, threading.Lock(), time.monotonic()
        self.sockets = []

    def say(self, words):
        with self.lock:
            self.log('%8.2f %s' % (time.monotonic() - self.start, words))

    def listen(self, port, way):
        door = socket.create_server((HOST, port))
        self.sockets.append(door)
        threading.Thread(target=self.doorman, args=(door, way), daemon=True).start()

    def doorman(self, door, way):
        while True:
            try:
                connection, _ = door.accept()
            except OSError:
                return
            with self.lock:
                self.count += 1
                number = self.count
            threading.Thread(target=self.serve, args=(connection, way, number), daemon=True).start()

    def serve(self, connection, way, number):
        self.say(f'#{number} {way} open')
        begun, reason = time.monotonic(), 'closed by the game'
        try:
            with connection:
                getattr(self, way)(connection, connection.makefile('rb'), number)
        except EOFError:
            pass
        except OSError as error:
            reason = f'closed by the game ({error.__class__.__name__})'
        self.say(f'#{number} {way} over after {time.monotonic() - begun:.1f} s: {reason}')

    def until_gone(self, stream):
        while stream.read(1):
            pass

    def enter(self, stream, connection, number):
        """The handshake and the login start. A look from the server list gets its answer and ends here."""
        _, body = read_packet(stream)
        protocol, host, port, wants = handshake(body)
        self.say(f'#{number} handshake {protocol} {host}:{port} {"status" if wants == 1 else "login"}')
        if wants == 1:
            status(stream, connection, protocol)
            raise EOFError
        _, body = read_packet(stream)
        return protocol, body.read(read_varint(body)).decode()

    def silent(self, connection, stream, number):
        self.until_gone(stream)

    def deaf(self, connection, stream, number):
        self.enter(stream, connection, number)
        self.until_gone(stream)

    def key(self, connection, stream, number):
        protocol, _ = self.enter(stream, connection, number)
        connection.sendall(encryption_request(protocol))
        self.until_gone(stream)

    def login(self, connection, stream, number):
        protocol, name = self.enter(stream, connection, number)
        connection.sendall(login_success(protocol, name))
        self.until_gone(stream)

    def slow(self, connection, stream, number):
        protocol, _ = self.enter(stream, connection, number)
        time.sleep(20)
        connection.sendall(packet(3, varint(256)))
        # The rest in crumbs: half a packet is a sign of life too.
        whole = compressed(goodbye('The slow server says goodbye'))
        for crumb in (whole[:5], whole[5:10], whole[10:]):
            time.sleep(20)
            connection.sendall(crumb)
        self.until_gone(stream)

    def closes(self, connection, stream, number):
        connection.shutdown(socket.SHUT_RDWR)

    def late(self, connection, stream, number):
        protocol, name = self.enter(stream, connection, number)
        time.sleep(25)
        connection.sendall(goodbye('A late goodbye'))
        self.until_gone(stream)

    def hears(self, connection, stream, number):
        protocol, name = self.enter(stream, connection, number)
        # As a server with plugins does, it names channels of its own first: many clients only answer that with theirs.
        ours = b'\0'.join([b'lunar:apollo', b'lunarclient:pm', b'apollo:json', b'badlion:mods', b'minecraft:register', b'fabric:registry/sync'])
        connection.sendall(login_success(protocol, name) + (joined() + packet(0x3F, text('REGISTER') + ours) if protocol == 47 else packet(1, text('minecraft:register') + ours)))
        connection.settimeout(20)
        while True:
            kind, body = read_packet(stream)
            whole = body.read()
            try:
                inside = io.BytesIO(whole)
                channel = inside.read(read_varint(inside)).decode()
                rest = inside.read()
            except (EOFError, UnicodeDecodeError):
                continue
            # A channel's name; what follows is a text of its own or names with a zero between them.
            if re.fullmatch(r'[\w.-]+[:|][\w./-]+|REGISTER', channel):
                self.say(f'#{number} says {channel}: ' + re.sub(r'[^ -~]+', ' ', rest.decode('latin1')).strip()[:1500] + f' ({len(rest)} bytes)')

    # ---- A world ----

    def into(self, connection, stream, number):
        protocol, name = self.enter(stream, connection, number)
        if protocol != 47:
            raise EOFError
        return name

    def live(self, connection, stream, number):
        """Until the game leaves. It hears from the server every few seconds, and what it says goes to the log by number: a test sees that no chat was sent."""
        gone = threading.Event()

        def pulse():
            while not gone.wait(5):
                try:
                    connection.sendall(packet(0, varint(1)))
                except OSError:
                    return
        threading.Thread(target=pulse, daemon=True).start()
        heard = {}
        try:
            while True:
                kind, body = read_packet(stream)
                heard[kind] = heard.get(kind, 0) + 1
                if kind == 0x17 and body.read(read_varint(body)) == b'lunar:apollo':
                    said = body.read()
                    if b'TransferResponse' in said:
                        self.say(f'#{number} sent on: ' + {1: 'accepted', 2: 'refused'}.get(said[-1], str(said[-1])))
        finally:
            gone.set()
            self.say(f'#{number} heard ' + ', '.join(f'0x{kind:02x}: {count}' for kind, count in sorted(heard.items())))

    def world(self, connection, stream, number, wait=0):
        name = self.into(connection, stream, number)
        time.sleep(wait)
        # The place first, then the chunks, a few every tick: as Minecraft's own server does.
        connection.sendall(login_success(47, name) + joined() + placed())
        for part in chunks():
            connection.sendall(part)
            time.sleep(.05)
        self.say(f'#{number} world sent')
        self.live(connection, stream, number)

    def crowd(self, connection, stream, number):
        name = self.into(connection, stream, number)
        connection.sendall(login_success(47, name) + joined() + placed() + b''.join(chunks()) + players(80, 12))
        self.live(connection, stream, number)

    def slowworld(self, connection, stream, number):
        self.world(connection, stream, number, 5)

    def sendson(self, connection, stream, number):
        threading.Timer(2.5, lambda: [connection.sendall(whole) for whole in (apollo_on('transfer'), transfer('localhost:25611'))]).start()
        self.world(connection, stream, number)

    def refuses(self, connection, stream, number):
        self.into(connection, stream, number)
        connection.sendall(goodbye('The made-up server refuses'))
        self.until_gone(stream)

    def kicks(self, connection, stream, number):
        connection.sendall(login_success(47, self.into(connection, stream, number)) + joined() + placed())
        time.sleep(.1)
        connection.sendall(farewell('The made-up server kicks'))
        self.until_gone(stream)

    def pack(self, connection, stream, number):
        connection.sendall(login_success(47, self.into(connection, stream, number)) + joined() + packet(0x48, text('http://127.0.0.1:9/pack.zip') + text('0' * 40)))
        self.live(connection, stream, number)

    def limbo(self, connection, stream, number):
        connection.sendall(login_success(47, self.into(connection, stream, number)) + joined() + placed())
        self.live(connection, stream, number)

    def placeless(self, connection, stream, number):
        connection.sendall(login_success(47, self.into(connection, stream, number)) + joined() + b''.join(chunks()))
        time.sleep(1.5)
        connection.sendall(placed())
        self.say(f'#{number} place sent')
        self.live(connection, stream, number)

    def names(self, port):
        door = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        door.bind((HOST, port))
        self.sockets.append(door)
        threading.Thread(target=self.answer_names, args=(door,), daemon=True).start()

    def answer_names(self, door):
        while True:
            try:
                question, sender = door.recvfrom(512)
            except ConnectionResetError:
                continue
            except OSError:
                return
            parts, at = [], 12
            while question[at]:
                parts.append(question[at + 1:at + 1 + question[at]].decode('ascii', 'replace'))
                at += 1 + question[at]
            name = '.'.join(parts)
            slow = 'slowsrv' in parts
            self.say(f'lookup {name} {"no answer" if slow else "does not exist"}')
            if not slow:
                door.sendto(question[:2] + b'\x81\x83' + question[4:6] + bytes(6) + question[12:at + 5], sender)

    def close(self):
        for one in self.sockets:
            one.close()


def main():
    options = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    options.add_argument('--log')
    path = options.parse_args().log
    out = open(path, 'w', encoding='utf-8') if path else sys.stdout
    server = Server(lambda line: print(line, file=out, flush=True))
    for port, way in WAYS.items():
        server.listen(port, way)
    server.names(NAMES)
    server.say('ready')
    threading.Event().wait()


if __name__ == '__main__':
    main()
