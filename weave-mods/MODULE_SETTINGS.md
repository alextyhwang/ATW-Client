# How a mod shows its settings in the menu

The format in which our 1.8.9 mods describe themselves to the game's Mods page, for adding a mod, a setting or something movable in the HUD editor.
ATW Rebrand reads it (`AtwMod`) when the window first opens. A mod that is missing, or too old to describe itself, has no card. No jar depends on another: everything passed between them is a
plain Java type.

1. Add the resource `META-INF/atw-module` holding one class name, by custom the mod's `*Settings` class.
2. Give that class `public static Map<String, Object> describe()`. It runs once, on the game thread, after every mod has started. Return null if the mod did not start.
   A jar with several mods returns a `List` of such maps instead, as `OverlaySettings` does.
3. Test it without the game, as `SafeWalkTest` and the `*SettingsTest` classes do: call `describe()`, then `get` and `set` of each row.

## The mod

| Module key | Type | Meaning |
|---|---|---|
| `id` | String | The Weave mod id. Also the icon's name in `res/mod-icons` |
| `name`, `about` | String | Card title, and what the mod does while `res/mod-texts.json` has no words for its id |
| `get`, `set` | Supplier / Consumer of Boolean | The card's switch. Leave both out for a mod that is always on |
| `settings` | List of Map | The rows, in order |
| `hud` | List of Map | What the player can drag in the HUD editor, see below |
| `lunar` | String | The id of one of Lunar's mods, lower case. The module then has no card of its own: it is the page behind Lunar's card, which keeps its switch |
| `credit` | String | A short line under what the mod does, such as who changed it |

## A setting

| Setting key | Type | Meaning |
|---|---|---|
| `type` | String | `group`, `fold`, `switch`, `choice`, `color`, `key`, `secret` or `button`. Others are skipped |
| `name`, `text` | String | Label and one-line tooltip |
| `get`, `set` | Supplier / Consumer of Object | Boolean for a switch, one of `choices` for a choice, ARGB as Integer for a color, an LWJGL key code for a key (0 is none) |
| `default` | same as `get` | Shows the reset button. Leave out for things with no sensible default |
| `choices` | List of String | Labels for a choice. For a color a list of Integer |
| `label`, `press` | String, Supplier of String | A button's words, and its action, which returns a short reply to show |
| `opens` | String | `hud` for a button that leads to the HUD editor |
| `note` | Supplier of String | Optional short state shown beside the control, such as `Not available` |

- `group` is a heading; `fold` is one that starts closed, for things rarely needed.
- A `secret` must return only masked text or an empty string from `get`, and gets the typed value through `set`, or an empty string to forget it.
- `get` and `note` are read on every frame while the page is open and never while it is closed, so keep them cheap.
- `set` runs on the game thread, applies at once and saves where the mod keeps its settings, through the same code as its commands. It may throw `IllegalArgumentException` with a short message for
  the player.
- An exception in one mod affects only that mod's rows. The log gets its class but not its message, which could hold what was typed.

## Something to drag in the HUD editor

Each entry of `hud` has a `name`; `area`, a supplier of `float[]{left, top, width, height}` in interface pixels, or null while it is not on the screen;
`move`, a consumer of `float[]{left, top}`; and the Runnables `draw`, which the editor
calls in every frame because the mod itself draws nothing while a menu is open, `done`, after a drag, which saves, and `reset`.
