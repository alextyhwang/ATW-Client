# How a mod shows its settings in the menu

ATW Rebrand's Mods page finds our mods when the window first opens. A mod that is
missing, or too old to describe itself, has no card. No jar depends on another:
everything passed between them is a plain Java type.

1. Add the resource `META-INF/atw-module` holding one class name.
2. Give that class `public static Map<String, Object> describe()`. It runs once, on the
   game thread, after every mod has started. Return null if the mod did not start.

| Module key | Type | Meaning |
|---|---|---|
| `id` | String | The Weave mod id. Also the icon's name in `res/mod-icons` |
| `name`, `about` | String | Card title, and what the mod does while `res/mod-texts.json` has no words for its id |
| `get`, `set` | Supplier / Consumer of Boolean | The card's switch. Leave both out for a mod that is always on |
| `settings` | List of Map | The rows, in order |

| Setting key | Type | Meaning |
|---|---|---|
| `type` | String | `group`, `fold`, `switch`, `choice`, `key`, `secret` or `button`. Others are skipped |
| `name`, `text` | String | Label and one-line tooltip |
| `get`, `set` | Supplier / Consumer of Object | Boolean for a switch, one of `choices` for a choice, an LWJGL key code for a key (0 is none) |
| `default` | same as `get` | Shows the reset button. Leave out for things with no sensible default |
| `choices` | List of String | Labels for a choice |
| `label`, `press` | String, Supplier of String | A button's words, and its action, which returns a short reply to show |
| `note` | Supplier of String | Optional short state shown beside the control, such as `Not available` |

`group` is a heading; `fold` is one that starts closed, for things rarely needed.
A `secret` must return only masked text or an empty string from `get`, and gets the typed
value through `set`, or an empty string to forget it.

`get` and `note` are read on every frame while the page is open and never while it is
closed, so keep them cheap. `set` runs on the game thread, applies at once and saves
where the mod keeps its settings, through the same code as its commands. It may throw
`IllegalArgumentException` with a short message for the player.
An exception in one mod affects only that mod's rows.
