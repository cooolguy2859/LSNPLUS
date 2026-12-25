// Run against `wrangler dev`: node test.mjs
import assert from "node:assert";
const base = "ws://127.0.0.1:8787/ws?server=lifesteal/alcatraz&party=lsnplus-global&name=";
function open(name) {
  return new Promise((resolve, reject) => {
    const socket = new WebSocket(base + name);
    socket.inbox = [];
    socket.onmessage = event => socket.inbox.push(JSON.parse(event.data));
    socket.onopen = () => resolve(socket);
    socket.onerror = reject;
  });
}
const pause = () => new Promise(done => setTimeout(done, 700));
const say = (socket, message) => socket.send(JSON.stringify(message));
const got = (socket, type) => socket.inbox.filter(message => message.t === type);

const a = await open("Alice"), b = await open("Bob");
await pause();
assert.equal(got(a, "hello").length, 1);
say(a, { t: "enemy", action: "add", name: "Villain" });
await pause();
assert.deepEqual(got(b, "enemies").at(-1).enemies, ["Villain"]);
assert.equal(got(a, "saved").length, 1);
say(a, { t: "ping", dim: "minecraft:overworld", x: 1, y: 2, z: 3 });
say(a, { t: "mark", target: "Villain" });
say(a, { t: "chat", body: "hi", uuid: "u" });
await pause();
assert.equal(got(b, "ping")[0].player, "Alice");
assert.equal(got(a, "ping").length, 0);
assert.equal(got(b, "mark").at(-1).target, "Villain");
assert.equal(got(b, "chat")[0].chat[0].body, "hi");
const c = await open("Carol");
await pause();
assert.deepEqual(got(c, "hello")[0].enemies, ["Villain"]);
assert.equal(got(c, "mark")[0].target, "Villain");
say(b, { t: "join", party: "private1", server: "lifesteal/alcatraz" });
await pause();
say(a, { t: "ping", dim: "minecraft:overworld", x: 4, y: 5, z: 6 });
a.close();
await pause();
assert.equal(got(b, "ping").length, 1, "a private party hears no public pings");
assert.equal(got(c, "ping").length, 1);
assert.equal(got(c, "mark").at(-1).target, "", "marks clear when the marker leaves");
say(c, { t: "enemy", action: "remove", name: "villain" });
await pause();
assert.deepEqual(got(b, "enemies").at(-1).enemies, []);
console.log("live service: all checks passed");
process.exit(0);
