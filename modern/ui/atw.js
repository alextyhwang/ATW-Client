// Runs before Lunar's menu page and lets the ATW menus ask it things: Lunar's mods, their settings
// and the accounts. All of that is Lunar's; the page is only its plainest door.
// Page to game: a console line starting with "ATW>", which com.atw.modern.link.Bridge reads.
// Game to page: /atw-state.json, written by the same class. The page cannot use the network.
(() => {
  'use strict';
  let state = { n: 0, commands: [] }, lunar = null, invoke = null, done = 0;
  // Long messages go in pieces; one console line holds only so much.
  let sent = 0;
  const tell = (what, value) => {
    const text = btoa(unescape(encodeURIComponent(JSON.stringify({ what, value })))), id = ++sent, pieces = Math.ceil(text.length / 6000);
    for (let i = 0; i < pieces; i++) console.log(`ATW>${id}|${i}|${pieces}|${text.slice(i * 6000, (i + 1) * 6000)}|`);
  };

  // Lunar's settings are 8 MB of text, so they are read once and kept until something changes.
  let kept = null;
  const settings = async (fresh) => {
    if (!kept || fresh) kept = JSON.parse(await lunar.requestPayload('settings', ''));
    return kept;
  };
  const slim = (o) => ({ id: o.id, name: o.name, text: o.description, type: o.type, value: o.value, def: o.default, plain: o.isDefault, hidden: o.isHidden, min: o.min, max: o.max, kind: o.value_type, round: o.roundTo,
    choices: o.choices && o.choices.slice(0, 200).map((c) => ({ id: c.id, name: c.name })), clash: o.clashesWith && o.clashesWith.length > 0, children: (o.children || []).map(slim) });
  const card = (m) => ({ id: m.id, name: m.name, text: m.description, on: m.enabled, allowed: m.allowed, tags: m.categories, words: m.aliases, children: (m.children || []).map(card) });
  const mods = async () => tell('mods', JSON.parse(await lunar.requestPayload('mods', '')).details.map(card));
  const options = async (key, fresh) => {
    const all = await settings(fresh);
    tell('options', { key, list: ((key in all && Array.isArray(all[key])) ? all[key] : all.features[key] || []).map(slim) });
  };

  const accounts = async () => {
    try { tell('accounts', JSON.parse(await lunar.requestPayload('accounts', ''))); } catch (e) { /* asked again later */ }
  };
  // The game asks again until something opens. A busy page hears all of that at once, and pressing
  // every time would open the editor again after the player has closed it.
  let pressed = 0;
  const press = async (button, asked) => {
    const now = Date.now();
    if (now - asked > 1500 || now - pressed < 1500) return;
    pressed = now;
    await lunar.onClick(button);
  };
  // Lunar's HUD editor has a logo and buttons in its middle. ATW Options has its own there, drawn by the game below this page,
  // so Lunar's are hidden before they are ever painted. They come back when its own menus are asked for.
  let ours = true, hidden = null, view = '';
  const tidy = () => {
    if (hidden && (!hidden.isConnected || !ours)) { hidden.style.visibility = ''; hidden = null; }
    if (!ours || hidden || !(view || location.pathname).endsWith('/hud')) return;
    const words = document.evaluate("//*[translate(normalize-space(text()),'MODS','mods')='mods']", document.body, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null).singleNodeValue;
    if (!words) return;
    let block = words;
    for (let up = words.parentElement; up && up !== document.body; up = up.parentElement) {
      const box = up.getBoundingClientRect();
      if (box.width > innerWidth * 0.6 || box.height > innerHeight * 0.6) break;
      block = up;
    }
    hidden = block;
    hidden.style.visibility = 'hidden';
    tell('middle', Math.round(block.getBoundingClientRect().width) + 'x' + Math.round(block.getBoundingClientRect().height));
  };
  new MutationObserver(tidy).observe(document, { childList: true, subtree: true });

  const run = async (command) => {
    if (command.do === 'middle') { ours = command.args[0] === 'ours'; tidy(); return; }
    if (command.do === 'mods') await mods();
    else if (command.do === 'options') await options(command.args[0], command.args[1] === 'fresh');
    else if (command.do === 'accounts') await accounts();
    else if (command.do === 'click') await press(command.args[0], Number(command.args[1]));
    else if (command.do === 'invoke') { await invoke(...command.args); if (command.args[0] === 'accounts') await accounts(); }
  };

  const poll = async () => {
    try {
      const next = JSON.parse(await (await fetch('/atw-state.json?' + Date.now())).text());
      if (next.session !== state.session || next.n !== state.n) {
        const fresh = next.session !== state.session;
        if (fresh) done = 0;
        state = next;
        if (fresh && lunar) { tell('ready', location.pathname); accounts(); }
        if (lunar) for (const c of next.commands) if (c.n > done) { done = c.n; try { await run(c); } catch (e) { tell('trouble', c.do + ': ' + e); } }
      }
    } catch (e) { /* being written, or no game yet */ }
    setTimeout(poll, 120);
  };

  const attach = () => {
    lunar = window.lunar;
    invoke = window.lunarInternalInvoke;
    const route = lunar.setActiveRoute.bind(lunar);
    lunar.setActiveRoute = (path) => { tell('route', path); view = path; tidy(); return route(path); };
    window.lunarInternalInvoke = (...args) => invoke(...args).then((answer) => { if (args[0] === 'accounts') accounts(); return answer; });
    // Whichever of the two is up first, the other says so.
    if (state.session) { tell('ready', location.pathname); accounts(); }
  };

  const wait = setInterval(() => {
    if (!window.lunar || !window.lunar.requestPayload || !window.lunarInternalInvoke) return;
    clearInterval(wait);
    attach();
  }, 5);
  poll();
})();
