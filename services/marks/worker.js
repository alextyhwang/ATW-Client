import { DurableObject } from "cloudflare:workers";

/*
 * Who is on ATW right now (docs/CLIENT_MARKS.md). An open connection is the whole record: nothing is stored, logged or kept after it closes.
 *
 *   server  {"nonce": TEXT}
 *   game    {"me": {"id", "until", "key", "sig", "proof"}}     optional: "I am this player", with Mojang's certificate
 *   server  {"me": true}
 *   game    {"who": [ID, ...]}                                 at most MOST ids, 32 hex digits each
 *   server  {"on": [ID, ...]}                                  those of them who are on ATW
 *   game    ping                                               every two minutes; answered without waking anything
 */
const MOST = 200, LONGEST = 16384, CROWD = 5000;
const SILENT = 270_000;                 // two missed pings and a bit: the computer went off without a goodbye
const BURST = 8, REFILL = 80_000;       // questions at once, and how long one takes to come back. The game asks more slowly than this.
const KEYS_AT = "https://api.minecraftservices.com/publickeys", KEYS_FOR = 86_400_000;
const ID = /^[0-9a-f]{12}4[0-9a-f]{3}[89ab][0-9a-f]{15}$/;

export default {
  fetch(request, env) {
    if (new URL(request.url).pathname !== "/v1" || request.headers.get("Upgrade") !== "websocket") return new Response(null, { status: 404 });
    return env.ROOM.get(env.ROOM.idFromName("all")).fetch(request);
  },
};

export class Room extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.here = new Map();              // id -> its connections
    this.asked = new WeakMap();
    this.keys = null;
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    for (const socket of ctx.getWebSockets()) this.enter(socket, socket.deserializeAttachment()?.id);
  }

  fetch() {
    if (this.ctx.getWebSockets().length >= CROWD) return new Response(null, { status: 503 });
    const [theirs, ours] = Object.values(new WebSocketPair());
    const nonce = base64(crypto.getRandomValues(new Uint8Array(32)));
    this.ctx.acceptWebSocket(ours);
    ours.serializeAttachment({ nonce, since: Date.now() });
    ours.send(JSON.stringify({ nonce }));
    return new Response(null, { status: 101, webSocket: theirs });
  }

  async webSocketMessage(socket, message) {
    let said;
    try {
      if (typeof message !== "string" || message.length > LONGEST) throw 0;
      said = JSON.parse(message);
      if (Array.isArray(said.who) ? said.who.length > MOST || !said.who.every(id => typeof id === "string") : typeof said.me !== "object" || !said.me) throw 0;
    } catch {
      return socket.close(4000);
    }
    if (said.who) {
      if (!this.may(socket)) return socket.close(4008);
      return socket.send(JSON.stringify({ on: [...new Set(said.who)].filter(id => this.on(id)) }));
    }
    const about = socket.deserializeAttachment();
    // The nonce is used up by the first try, so a proof is good for one connection only.
    if (!about.nonce) return socket.close(4000);
    const nonce = about.nonce;
    delete about.nonce;
    socket.serializeAttachment(about);
    if (!await this.proven(said.me, nonce)) return socket.close(4001);
    if (socket.readyState !== WebSocket.OPEN) return;
    about.id = said.me.id;
    socket.serializeAttachment(about);
    this.enter(socket, about.id);
    socket.send('{"me":true}');
  }

  webSocketClose(socket) {
    this.leave(socket);
    socket.close();
  }

  webSocketError(socket) {
    this.leave(socket);
  }

  enter(socket, id) {
    if (id) this.here.set(id, (this.here.get(id) ?? new Set()).add(socket));
  }

  leave(socket) {
    const id = socket.deserializeAttachment()?.id, all = this.here.get(id);
    if (all?.delete(socket) && !all.size) this.here.delete(id);
  }

  on(id) {
    for (const socket of this.here.get(id) ?? []) {
      const heard = this.ctx.getWebSocketAutoResponseTimestamp(socket)?.getTime() ?? socket.deserializeAttachment().since;
      if (Date.now() - heard < SILENT) return true;
    }
    return false;
  }

  may(socket) {
    const now = Date.now(), last = this.asked.get(socket) ?? { left: BURST, at: now };
    const left = Math.min(BURST, last.left + (now - last.at) / REFILL) - 1;
    this.asked.set(socket, { left: Math.max(left, 0), at: now });
    return left >= 0;
  }

  /** Mojang signed "this key belongs to this player until then", and whoever is asking has the key: they signed our nonce with it. */
  async proven({ id, until, key, sig, proof }, nonce) {
    try {
      if (!ID.test(id) || !Number.isSafeInteger(until) || until < Date.now()) return false;
      const theirs = bytes(key), about = new Uint8Array(24 + theirs.length);
      about.set(id.match(/../g).map(pair => parseInt(pair, 16)));
      new DataView(about.buffer).setBigInt64(16, BigInt(until));
      about.set(theirs, 24);
      let signed = false;
      for (const mojang of await this.mojang()) signed ||= await verify("SHA-1", mojang, bytes(sig), about);
      return signed && await verify("SHA-256", theirs, bytes(proof), new TextEncoder().encode(`atw-marks:${nonce}:${id}`));
    } catch {
      return false;
    }
  }

  /** Mojang's public keys, asked for once a day. Without an answer the last ones stay, or those given at the deployment. */
  async mojang() {
    if (!this.keys || Date.now() - this.keys.at > KEYS_FOR) {
      let found;
      try {
        const answer = await fetch(this.env.KEYS_AT ?? KEYS_AT, { signal: AbortSignal.timeout(5000) });
        found = (await answer.json()).playerCertificateKeys.map(each => bytes(each.publicKey));
      } catch {
        found = this.keys?.found ?? JSON.parse(this.env.MOJANG_KEYS ?? "[]").map(bytes);
      }
      // Without any key it is asked again at once.
      if (!found.length) return [];
      this.keys = { found, at: Date.now() };
    }
    return this.keys.found;
  }
}

const bytes = text => Uint8Array.from(atob(text), letter => letter.charCodeAt(0));
const base64 = array => btoa(String.fromCharCode(...array));

async function verify(hash, key, signature, data) {
  const kind = { name: "RSASSA-PKCS1-v1_5", hash };
  return crypto.subtle.verify(kind, await crypto.subtle.importKey("spki", key, kind, false, ["verify"]), signature, data);
}
