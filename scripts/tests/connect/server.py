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
    25653 (UDP)     name lookups: _minecraft._tcp.slowsrv.* is never answered, everything else does not exist

An address that drops packets needs no server: 10.255.255.1. A name whose lookup hangs comes from SlowNames.java.
Every connection and how it ended goes to the log, so a test can see what the game left behind."""
import argparse, io, json, socket, struct, sys, threading, time, uuid

HOST = '127.0.0.1'
WAYS = {25601: 'silent', 25602: 'deaf', 25603: 'key', 25604: 'login', 25605: 'slow', 25606: 'closes', 25607: 'late'}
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
