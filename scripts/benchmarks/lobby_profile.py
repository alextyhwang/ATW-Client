"""Makes the budget of a frame from the stacks the test mod noted (Sampler.java): lobby_profile.py FILE [WORD]. With WORD: the most frequent whole ways through a method with that word."""
import collections, re, sys
from pathlib import Path

# The first rule that fits names the part. The special ones come before those they lie in.
RULES = [
    ('End of the frame: handing over, showing', r'Display\.(update|swapBuffers|processMessages)|swapBuffers|Minecraft\.updateDisplay'),
    ('Ticks: packets', r'PacketThreadUtil|FutureTask\.run|NetworkManager\.processReceivedPackets|NetHandlerPlayClient\.handle'),
    ('Ticks: entities', r'runTick.*(updateEntities|updateEntity\b)'),
    ('Ticks: particles', r'runTick.*EffectRenderer\.'),
    ('Ticks: the rest', r'Minecraft\.runTick'),
    ('Player list', r'GuiPlayerTabOverlay|renderPlayerlist'),
    ('Sidebar', r'renderScoreboard'),
    ('Chat', r'GuiNewChat'),
    ('Our map', r'optimalzone[^;]*[mM]ap|Minimap'),
    ('Names above heads', r'crowd\.(Names|Labels|Letters)|renderName|renderLivingLabel|drawLabel|renderOffsetLivingLabel|AboveHeadRenderer|LabelBridge'),
    ('Bodies, armor and outlines in one batch', r'optimalzone\.crowd\.(?!GlThings)'),
    ('Outlines through walls', r'OccludedPlayer|StencilBatch|Outline'),
    ('Armor, items in hands, capes, second layers', r'crowd\.GlThings|renderLayers|doRenderLayer'),
    ('Armor stands', r'ArmorStand'),
    ('Item frames', r'FrameWood|FrameMaps|RenderItemFrame'),
    ('Players', r'RenderPlayer|AbstractClientPlayer'),
    ('Signs, banners, chests, heads', r'TileEntity\w*Renderer|TileEntityRendererDispatcher'),
    ('Round shadows', r'ground\.Shadows|renderShadow'),
    ('Other entities, and finding them', r'RenderGlobal\.renderEntities|RenderManager'),
    ('Particles', r'EffectRenderer\.render|renderParticles|renderLitParticles'),
    ('Ground: building and upload', r'updateChunks|ChunkRenderDispatcher|uploadChunk'),
    ('Ground: what is in view', r'setupTerrain|Frustum|ClippingHelper'),
    ('Ground: drawing', r'renderBlockLayer|RenderList|VboRenderList'),
    ('Own hand', r'renderHand|ItemRenderer\.'),
    ('Screen: the rest of the HUD', r'renderGameOverlay|GuiIngame|updateCameraAndRender.*(EventBus|lunar).*[hH]ud|setupOverlayRendering'),
    ('World: sky, fog, light, camera', r'renderWorldPass|renderWorld\b|updateLightmap|getMouseOver|renderSky'),
    ('The rest of the frame', r''),
]


def read(file):
    about, threads, chip, stacks = {}, [], [], []
    for line in Path(file).read_text('utf8').splitlines():
        if line.startswith('# frames'): about = {key: float(value) for key, value in re.findall(r'(\w+)=([\d.]+)', line)}
        elif line.startswith('# thread '): threads.append((float(line.split(' ', 3)[2]), line.split(' ', 3)[3]))
        elif line.startswith('# chip '): chip.append((float(line.split(' ', 4)[2]), float(line.split(' ', 4)[3]), line.split(' ', 4)[4]))
        elif line:
            stack, count = line.rsplit(' ', 1); part, _, stack = stack.partition(';'); stacks.append((part, stack, int(count)))
    return about, threads, chip, stacks


def short(frame):
    owner, _, method = frame.rpartition('.')
    return owner.rsplit('.', 1)[-1] + '.' + method


def table(file, word=None, frame=None):
    """FRAME: milliseconds of a frame nobody looked at; the shares are put on that."""
    about, threads, chip, stacks = read(file)
    total = sum(count for *_, count in stacks); frame = frame or about['seconds'] * 1000 / about['frames']; each = frame / total
    if word:
        ways = collections.Counter()
        for _, stack, count in stacks:
            frames = stack.split(';')
            at = next((i for i, one in enumerate(frames) if re.search(word, one)), None)
            if at is not None: ways[' > '.join(short(one) for one in frames[at:at + 14])] += count
        print(f'{sum(ways.values()) * each:.3f} ms of {frame:.3f}'); [print(f'{count * each:7.4f}  {way}') for way, count in ways.most_common(25)]; return
    sums, native, where, tops = collections.Counter(), collections.Counter(), collections.defaultdict(collections.Counter), collections.defaultdict(collections.Counter)
    # A frame with a tick: marked by the sampler after the tick, and the tick itself.
    listed = Path(str(file) + '.frames'); kinds = [line.split()[2] == '1' for line in listed.read_text().splitlines() if line[0] != '#'] if listed.exists() else []
    many = {True: sum(kinds), False: len(kinds) - sum(kinds)}; by = collections.defaultdict(collections.Counter); per = collections.Counter()
    for part, stack, count in stacks:
        tick = part.endswith('+') or 'Minecraft.runTick' in stack; part = part.rstrip('+'); per[part] += count
        name = next(name for name, rule in RULES if re.search(rule, stack))
        by[name][tick] += count; sums[name] += count; where[name][part] += count
        last = stack.rsplit(';', 1)[-1]
        if last.endswith('*'): native[name] += count
        ours = next((one for one in reversed(stack.split(';')) if not re.match(r'(java|jdk|sun|org\.lwjgl)\.', one)), last)
        tops[name][short(ours)] += count
    split = all(many.values()); of = {kind: (lambda count, kind=kind: f'{count * each * len(kinds) / many[kind]:.2f}') if split else (lambda count: '-') for kind in many}
    print(f'\nThe game\'s thread, {frame:.3f} ms a frame, {total} looks. "in OpenGL" is time inside the driver or the system.' + (f' One frame in {len(kinds) / many[True]:.1f} has a tick.' if split else ''))
    print('\n| Part | ms a frame | in OpenGL | without a tick | with a tick | stand, turn, walk, fight, list | most of it |\n| --- | --- | --- | --- | --- | --- | --- |')
    for name, count in sums.most_common():
        parts = ' '.join(f'{where[name][part] / max(1, per[part]) * 100:.0f}%' for part in ('stand', 'turn', 'walk', 'fight', 'list'))
        print(f'| {name} | {count * each:.3f} | {native[name] * each:.3f} | {of[False](by[name][False])} | {of[True](by[name][True])} | {parts} | ' + ', '.join(f'{one} {n * each:.3f}' for one, n in tops[name].most_common(3)) + ' |')
    if split: print(f'| **All** | {frame:.3f} | {sum(native.values()) * each:.3f} | {of[False](sum(one[False] for one in by.values()))} | {of[True](sum(one[True] for one in by.values()))} | | |')
    if chip: print('\nFrom each of Minecraft\'s sections to the next, by plain clocks in every 16th frame, ms on the game\'s thread / until the graphics chip had drawn it: ' + ', '.join(f'{name} {own:.3f}/{ms:.3f}' for ms, own, name in sorted(chip, key=lambda one: -one[1])[:14]))
    if threads:
        print(f'\nOther threads, share of one core: ' + ', '.join(f'{name} {seconds / about["seconds"] * 100:.0f}%' for seconds, name in sorted(threads, reverse=True)[:12]) +
              f'; Java itself (collector, compiler) and the driver\'s threads {(about["processor"] - sum(s for s, _ in threads)) / about["seconds"] * 100:.0f}%')


if __name__ == '__main__': table(*sys.argv[1:3])
