// node test.mjs     (Node 22 or newer; the first time npx fetches wrangler)
// Runs the service on this computer with made-up accounts and a stand-in for Mojang's public keys. Nothing is deployed.
// node test.mjs --stay ID...   keeps it running for a test game, with these players on ATW. Mojang's stand-in then also gives certificates
// (-Datw.look.test=http://127.0.0.1:8798). Dawn's says yes for ids that end in 0 (-Datw.marks.dawn.test, the same address).
import { spawn } from "node:child_process";
import { createSign, generateKeyPairSync, randomUUID } from "node:crypto";
import { createServer } from "node:http";
import assert from "node:assert/strict";

const PORT = 8797, MOJANG = 8798, AT = `ws://127.0.0.1:${PORT}/v1`;
const pair = bits => generateKeyPairSync("rsa", { modulusLength: bits });
const der = key => key.export({ type: "spki", format: "der" });
const mojang = pair(4096), stranger = pair(4096);
const sign = (hash, key, data) => createSign(hash).update(data).sign(key).toString("base64");

function account(signer = mojang, until = Date.now() + 3600e3, id = randomUUID().replaceAll("-", "")) {
  const keys = pair(2048), key = der(keys.publicKey), time = Buffer.alloc(8);
  time.writeBigInt64BE(BigInt(until));
  return { id, until, keys, key: key.toString("base64"), sig: sign("RSA-SHA1", signer.privateKey, Buffer.concat([Buffer.from(id, "hex"), time, key])) };
}

async function open() {
  const socket = new WebSocket(AT), heard = [], waiting = [];
  let closed;
  const over = new Promise(done => { closed = done; });
  socket.onmessage = ({ data }) => waiting.length ? waiting.shift()(data) : heard.push(data);
  socket.onclose = ({ code }) => { closed(code); waiting.splice(0).forEach(each => each(null)); };
  const next = () => heard.length ? Promise.resolve(heard.shift()) : new Promise(done => waiting.push(done));
  const ask = async what => { socket.send(typeof what === "string" ? what : JSON.stringify(what)); const said = await next(); return said?.startsWith("{") ? JSON.parse(said) : said; };
  const { nonce } = JSON.parse(await next());
  const enter = (who, changes = {}) => ask({ me: { id: who.id, until: who.until, key: who.key, sig: who.sig, proof: sign("RSA-SHA256", who.keys.privateKey, `atw-marks:${nonce}:${who.id}`), ...changes } });
  return { socket, ask, enter, over, nonce };
}

const cases = {
  async "players see each other, and only who is there"() {
    const [a, b] = [account(), account()], one = await open(), two = await open();
    assert.deepEqual(await one.enter(a), { me: true });
    assert.deepEqual(await one.ask({ who: [a.id, b.id, "x"] }), { on: [a.id] });
    assert.deepEqual(await two.enter(b), { me: true });
    assert.deepEqual((await one.ask({ who: [b.id, a.id] })).on.sort(), [a.id, b.id].sort());
    two.socket.close();
    await two.over;
    await new Promise(done => setTimeout(done, 200));
    assert.deepEqual(await one.ask({ who: [b.id] }), { on: [] });
    one.socket.close();
  },
  async "without an account marks are seen and nobody is there"() {
    const a = account(), one = await open(), guest = await open();
    await one.enter(a);
    assert.deepEqual(await guest.ask({ who: [a.id] }), { on: [a.id] });
    assert.equal(await guest.ask("ping"), "pong");
    one.socket.close(); guest.socket.close();
  },
  async "two games of one player: there until the last one ends"() {
    const a = account(), one = await open(), two = await open(), guest = await open();
    await one.enter(a); await two.enter(a);
    one.socket.close(); await one.over; await new Promise(done => setTimeout(done, 200));
    assert.deepEqual(await guest.ask({ who: [a.id] }), { on: [a.id] });
    two.socket.close(); guest.socket.close();
  },
  async "nobody can say they are somebody else"() {
    const a = account(), b = account(), guest = await open();
    const tries = {
      "another id": [a, { id: b.id }],
      "a certificate nobody signed": [account(stranger), {}],
      "an old certificate": [account(mojang, Date.now() - 1000), {}],
      "a longer time": [a, { until: a.until + 1 }],
      "somebody's certificate without the key": [a, { proof: sign("RSA-SHA256", b.keys.privateKey, "atw-marks:x") }],
      "a proof from another connection": [a, { proof: sign("RSA-SHA256", a.keys.privateKey, `atw-marks:${(await open()).nonce}:${a.id}`) }],
      "no key": [a, { key: null }],
    };
    for (const [name, [who, changes]] of Object.entries(tries)) {
      const one = await open();
      assert.equal(await one.enter(who, changes), null, name);
      assert.equal(await one.over, 4001, name);
      assert.deepEqual((await guest.ask({ who: [a.id, b.id, who.id] })).on, [], name);
    }
    guest.socket.close();
  },
  async "nonsense and too many questions end the connection"() {
    for (const each of ["{", "null", "[]", '{"who":5}', '{"who":[5]}', '{"me":null}', JSON.stringify({ who: Array(201).fill("a") }), "x".repeat(20000)]) {
      const one = await open();
      assert.equal(await one.ask(each), null);
      assert.equal(await one.over, 4000, each.slice(0, 20));
    }
    const one = await open();
    for (let i = 0; i < 8; i++) assert.deepEqual(await one.ask({ who: [] }), { on: [] });
    assert.equal(await one.ask({ who: [] }), null);
    assert.equal(await one.over, 4008);
  },
  async "anything but the one address is not there"() {
    for (const path of ["/", "/v1", "/v2"]) assert.equal((await fetch(`http://127.0.0.1:${PORT}${path}`)).status, 404);
  },
  async "80 players with 80 around each"() {
    const all = await Promise.all([...Array(80)].map(async () => { const who = account(), at = await open(); await at.enter(who); return { who, at }; }));
    const ids = all.map(each => each.who.id), begun = performance.now();
    for (const said of await Promise.all(all.map(each => each.at.ask({ who: ids })))) assert.equal(said.on.length, 80);
    console.log(`     80 answers in ${(performance.now() - begun).toFixed(0)} ms`);
    all.forEach(each => each.at.socket.close());
  },
};

const stay = process.argv[2] === "--stay" ? process.argv.slice(3) : null;
const keys = createServer((question, answer) => {
  if (stay) console.log(question.method, question.url);
  const said = value => answer.end(JSON.stringify(value));
  if (question.url.startsWith("/v2/profile/client-presence/")) return said({ onDawn: question.url.endsWith("0") });
  if (question.url !== "/player/certificates") return said({ playerCertificateKeys: [{ publicKey: der(mojang.publicKey).toString("base64") }] });
  const mine = account(mojang, undefined, stay[0]), pem = (key, type, name) => `-----BEGIN RSA ${name} KEY-----\n${key.export({ type, format: "der" }).toString("base64").replace(/.{76}/g, "$&\n")}\n-----END RSA ${name} KEY-----\n`;
  said({ keyPair: { privateKey: pem(mine.keys.privateKey, "pkcs8", "PRIVATE"), publicKey: pem(mine.keys.publicKey, "spki", "PUBLIC") }, publicKeySignatureV2: mine.sig, expiresAt: new Date(mine.until).toISOString() });
}).listen(MOJANG, "127.0.0.1");
const service = spawn("npx", ["--yes", "wrangler@4", "dev", "--port", PORT, "--ip", "127.0.0.1", "--var", `KEYS_AT:http://127.0.0.1:${MOJANG}`], { cwd: import.meta.dirname, shell: process.platform === "win32", detached: process.platform !== "win32", env: { ...process.env, CI: "1", WRANGLER_SEND_METRICS: "false" } });
let said = "";
for (const stream of [service.stdout, service.stderr]) stream.on("data", data => said += data);
let bad = 0;
try {
  for (let i = 0; ; i++) {
    try { await fetch(`http://127.0.0.1:${PORT}/`); break; } catch { if (i > 180) throw new Error("wrangler did not start:\n" + said); await new Promise(done => setTimeout(done, 500)); }
  }
  if (stay) {
    // The first is the player of the test game; it comes by itself.
    for (const id of stay.slice(1)) { const at = await open(); await at.enter(account(mojang, undefined, id)); setInterval(() => at.socket.send("ping"), 60e3); }
    const guest = await open();
    console.log("ready");
    for (;;) { await new Promise(done => setTimeout(done, 90e3)); console.log("on ATW:", (await guest.ask({ who: stay })).on.length, "of", stay.length); }
  }
  for (const [name, run] of Object.entries(cases)) {
    try { await run(); console.log("ok   " + name); } catch (error) { bad++; console.log("BAD  " + name + "\n" + error.stack); }
  }
} finally {
  if (process.platform === "win32") spawn("taskkill", ["/pid", service.pid, "/t", "/f"]); else process.kill(-service.pid);
  keys.close();
}
if (bad) console.log(said.slice(-3000));
process.exit(bad ? 1 : 0);
