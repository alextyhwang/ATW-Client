"""Replay a private 1.8.9 surface on NVIDIA through wgpu. No game or window needed."""

import argparse
from io import BytesIO
import json
from pathlib import Path
from time import perf_counter_ns
from zipfile import ZipFile
import zlib

import nbtlib
import numpy as np
from PIL import Image
import wgpu
from wgpu.backends.wgpu_native import _ffi

WIDTH, HEIGHT = 2560, 1440
COLOR, DEPTH = "rgba8unorm", "depth24plus-stencil8"
# Tile, tint and vanilla block IDs. Approximate other solid surfaces with stone.
TILES = [
    ("stone", (1, 1, 1), (1,)),
    ("grass_top", (.59, 1, .32), (2,)),
    ("dirt", (1, 1, 1), (3,)),
    ("leaves_oak_opaque", (.45, .85, .32), (18, 161)),
    ("sand", (1, 1, 1), (12,)),
    ("log_oak_top", (1, 1, 1), (17, 162)),
    ("water_still", (1, 1, 1), (8, 9)),
    ("snow", (1, 1, 1), (78, 80)),
    ("gravel", (1, 1, 1), (13,)),
]

SHADER = """
override camera_x: f32;
override camera_z: f32;
struct Vertex {
    @builtin(position) pos: vec4f,
    @location(0) uv: vec2f,
    @location(1) @interpolate(flat) tile: u32,
    @location(2) shade: f32,
    @location(3) fog: f32,
}
@group(0) @binding(0) var tiles: texture_2d_array<f32>;

@vertex fn vs(@location(0) p: vec3f, @location(1) uv: vec2f,
              @location(2) tile: u32, @location(3) shade: f32) -> Vertex {
    let delta = p - vec3f(camera_x, 100.0, camera_z);
    let z = dot(delta, vec3f(0.0, -0.48, -0.8772685));
    let y = dot(delta, vec3f(0.0, 0.8772685, -0.48));
    let clip = vec4f(delta.x * 0.803, y * 1.428, z * 1.00025 - 0.1, z);
    return Vertex(clip, uv, tile, shade, smoothstep(110.0, 275.0, length(delta)));
}

@fragment fn fs(v: Vertex) -> @location(0) vec4f {
    let pixel = vec2i(clamp(v.uv * 16.0, vec2f(0.0), vec2f(15.0)));
    let rgb = textureLoad(tiles, pixel, i32(v.tile), 0).rgb * v.shade;
    return vec4f(mix(rgb, vec3f(0.65, 0.83, 1.0), v.fog), 1.0);
}
"""


def surface(path):
    """Extract top solid or water blocks from the fixed coastal test route."""
    data = path.read_bytes()
    blocks = np.zeros((256, 288, 384), dtype=np.uint8)
    for cz in range(2, 20):
        for cx in range(24):
            i = 4 * (cz * 32 + cx)
            offset = int.from_bytes(data[i:i+3], "big") * 4096
            if not offset or data[offset+4] != 2:
                raise ValueError(f"Missing Zlib chunk {cx}, {cz}")
            size = int.from_bytes(data[offset:offset+4], "big")
            raw = zlib.decompress(data[offset+5:offset+4+size])
            level = nbtlib.File.parse(BytesIO(raw))["Level"]
            if (level["xPos"], level["zPos"]) != (cx, cz):
                raise ValueError("Chunk coordinate mismatch")
            for section in level["Sections"]:
                x, y, z = cx * 16, int(section["Y"]) * 16, (cz - 2) * 16
                ids = np.frombuffer(section["Blocks"], dtype=np.uint8)
                blocks[y:y+16, z:z+16, x:x+16] = ids.reshape(16, 16, 16)
    blocks[np.isin(blocks, [31, 32, 37, 38, 39, 40, 106, 111, 175])] = 0
    heights = 256 - np.argmax(blocks[::-1] != 0, axis=0)
    z, x = np.indices(heights.shape)
    ids = blocks[heights - 1, z, x]
    if not np.all(ids):
        raise ValueError("Empty terrain column")
    return heights, ids


def geometry(heights, ids):
    lookup = np.zeros(256, dtype=np.uint32)
    for i, (_, _, block_ids) in enumerate(TILES):
        lookup[list(block_ids)] = i
    faces, chunks = [], []
    uv = np.array([[0, 0], [0, 1], [1, 0], [1, 0], [0, 1], [1, 1]], dtype=np.float32)
    for dx, dz, shade in [(0, 0, 1), (1, 0, .76), (-1, 0, .65), (0, 1, .85), (0, -1, .7)]:
        if dx or dz:
            drops = np.maximum(heights - np.roll(heights, (-dz, -dx), (0, 1)), 0)
            if dx:
                drops[:, -1 if dx > 0 else 0] = 0
            else:
                drops[-1 if dz > 0 else 0, :] = 0
        else:
            drops = np.ones_like(heights)
        z, x = np.nonzero(drops)
        count = drops[z, x]
        z, x = np.repeat(z, count), np.repeat(x, count)
        y = heights[z, x] - (np.arange(len(x)) - np.repeat(count.cumsum() - count, count))
        v = np.empty((len(x), 6, 7), dtype=np.float32)
        v[:, :, 0] = x[:, None] + (uv[:, 0] if dx == 0 else int(dx > 0))
        v[:, :, 1] = y[:, None] - (uv[:, 1] if dx or dz else 0)
        v[:, :, 2] = z[:, None] + 32 + (uv[:, 0] if dx else int(dz > 0) if dz else uv[:, 1])
        v[:, :, 3:5] = uv
        v.view(np.uint32)[:, :, 5] = lookup[ids[z, x]][:, None]
        v[:, :, 6] = shade
        faces.append(v)
        chunks.append(z // 16 * 24 + x // 16)
    keys = np.concatenate(chunks)
    return np.concatenate(faces)[np.argsort(keys, kind="stable")], np.bincount(keys) * 6


def textures(pack):
    images = []
    with ZipFile(pack) as archive:
        for name, tint, _ in TILES:
            with Image.open(BytesIO(archive.read(f"assets/minecraft/textures/blocks/{name}.png"))) as im:
                if im.width != 16:
                    raise ValueError("This comparison uses the 16x ATW pack")
                tile = np.array(im.convert("RGBA").crop((0, 0, 16, 16)))
            tile[:, :, :3] = tile[:, :, :3] * tint
            images.append(tile)
    return np.stack(images)


class Replay:
    def __init__(self, adapter, vertices, counts, atlas, camera):
        self.device = d = adapter.request_device_sync(required_features=["timestamp-query"])
        self.period = _ffi.lib.wgpuQueueGetTimestampPeriod(d.queue._internal)
        if self.period <= 0:
            raise RuntimeError("Invalid GPU timestamp period")
        self.frame = d.create_texture(size=(WIDTH, HEIGHT, 1), format=COLOR,
                                      usage=wgpu.TextureUsage.RENDER_ATTACHMENT | wgpu.TextureUsage.COPY_SRC)
        self.depth = d.create_texture(size=(WIDTH, HEIGHT, 1), format=DEPTH,
                                      usage=wgpu.TextureUsage.RENDER_ATTACHMENT)
        self.color_view, self.depth_view = self.frame.create_view(), self.depth.create_view()
        tex = d.create_texture(size=(16, 16, len(atlas)), format=COLOR,
                               usage=wgpu.TextureUsage.TEXTURE_BINDING | wgpu.TextureUsage.COPY_DST)
        d.queue.write_texture(dict(texture=tex), atlas, dict(bytes_per_row=64, rows_per_image=16), tex.size)
        vs = d.create_shader_module(code=SHADER)
        attrs = [dict(format=fmt, offset=off, shader_location=i) for i, (fmt, off) in enumerate(
            [("float32x3", 0), ("float32x2", 12), ("uint32", 20), ("float32", 24)])]
        pipeline = d.create_render_pipeline(layout="auto", vertex=dict(module=vs, entry_point="vs",
            constants=dict(camera_x=camera[0], camera_z=camera[1]),
            buffers=[dict(array_stride=28, attributes=attrs)]), primitive=dict(topology="triangle-list"),
            depth_stencil=dict(format=DEPTH, depth_compare="less", depth_write_enabled=True),
            fragment=dict(module=vs, entry_point="fs", targets=[dict(format=COLOR)]))
        bind = d.create_bind_group(layout=pipeline.get_bind_group_layout(0),
                                   entries=[dict(binding=0, resource=tex.create_view(dimension="2d-array"))])
        buf = d.create_buffer_with_data(data=vertices, usage=wgpu.BufferUsage.VERTEX)
        self.bundles = {}
        for mode, lengths in (("single", [counts.sum()]), ("chunks", counts)):
            b = d.create_render_bundle_encoder(color_formats=[COLOR], depth_stencil_format=DEPTH)
            b.set_pipeline(pipeline)
            b.set_bind_group(0, bind)
            b.set_vertex_buffer(0, buf)
            start = 0
            for length in lengths:
                b.draw(int(length), 1, start, 0)
                start += int(length)
            self.bundles[mode] = b.finish()

    def run(self, mode, frames):
        d = self.device
        qs = d.create_query_set(type="timestamp", count=2 * frames)
        out = d.create_buffer(size=16*frames, usage=wgpu.BufferUsage.QUERY_RESOLVE | wgpu.BufferUsage.COPY_SRC)
        enc = d.create_command_encoder()
        for i in range(frames):
            rp = enc.begin_render_pass(
                color_attachments=[dict(view=self.color_view, load_op="clear", store_op="store",
                                        clear_value=(.65, .83, 1, 1))],
                depth_stencil_attachment=dict(view=self.depth_view, depth_clear_value=1, depth_load_op="clear",
                                              depth_store_op="store", stencil_clear_value=0,
                                              stencil_load_op="clear", stencil_store_op="store"),
                timestamp_writes=dict(query_set=qs, beginning_of_pass_write_index=2*i, end_of_pass_write_index=2*i+1))
            rp.execute_bundles([self.bundles[mode]])
            rp.end()
        enc.resolve_query_set(qs, 0, 2*frames, out, 0)
        cmd = enc.finish()
        start = perf_counter_ns()
        d.queue.submit([cmd])
        d.queue.on_submitted_work_done_sync()
        wall = (perf_counter_ns() - start) / frames / 1e6
        timestamps = np.frombuffer(d.queue.read_buffer(out), dtype="<u8").reshape(-1, 2)
        if np.any(timestamps[:, 1] <= timestamps[:, 0]):
            raise RuntimeError("GPU query failed")
        ms = (timestamps[:, 1] - timestamps[:, 0]) * (self.period / 1e6)
        qs.destroy()
        out.destroy()
        return wall, ms

    def pixels(self):
        raw = self.device.queue.read_texture(dict(texture=self.frame), dict(bytes_per_row=4*WIDTH), self.frame.size)
        return np.frombuffer(raw, np.uint8).reshape(HEIGHT, WIDTH, 4).copy()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("region", type=Path)
    parser.add_argument("pack", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--rounds", type=int, default=8)
    parser.add_argument("--scene", choices=("forest", "coast"), required=True)
    args = parser.parse_args()
    if not 1 <= args.rounds <= 20:
        parser.error("Use 1 to 20 rounds")
    args.output.mkdir(parents=True, exist_ok=False)
    vertices, counts = geometry(*surface(args.region))
    atlas = textures(args.pack)
    print(len(vertices), "quads,", len(counts), "chunks")
    apis = ["Vulkan", "OpenGL"]
    adapters = wgpu.gpu.enumerate_adapters_sync()
    runs = {}
    camera = (182.5, 310.5) if args.scene == "forest" else (119.5, 224.5)
    for api in apis:
        adapter, = [a for a in adapters if a.info["backend_type"] == api and
                    a.info["device"].split("/")[0] == "NVIDIA GeForce RTX 4070"]
        print(api, adapter.info["device"])
        runs[api] = Replay(adapter, vertices, counts, atlas, camera)
    modes = ["single", "chunks"]
    reference = None
    for api, replay in runs.items():
        for mode in modes:
            replay.run(mode, 8)
            pixels = replay.pixels()
            if reference is None:
                reference = pixels
                if pixels[:, :, 1].std() < 10:
                    raise RuntimeError("Blank output")
            delta = np.abs(reference.astype(np.int16) - pixels)
            changed = float(np.any(delta > 2, axis=2).mean())
            print(api, mode, "fraction differing >2 levels", changed)
            if mode == "single":
                Image.fromarray(pixels).save(args.output / f"{api}.png")
            if changed > .001:
                raise RuntimeError("Image mismatch")
    # Discard initial runs while pipelines and GPU clocks settle.
    for replay in runs.values():
        for _ in range(8):
            replay.run("chunks", 64)
    rows = []
    for i in range(args.rounds):
        for mode in (modes if i % 2 == 0 else modes[::-1]):
            for api in apis + apis[::-1]:
                replay = runs[api]
                replay.run(mode, 64)
                for _ in range(4):
                    wall, ms = replay.run(mode, 64)
                    rows.append(dict(round=i, api=api, mode=mode, wall_ms=wall, gpu_ms=ms.tolist()))
        apis.reverse()
    (args.output / "samples.json").write_text(json.dumps(rows), encoding="utf-8")
    for api, replay in runs.items():
        replay.device.destroy()
        for mode in modes:
            selected = [r for r in rows if r["api"] == api and r["mode"] == mode]
            gpu = np.concatenate([r["gpu_ms"] for r in selected])
            print(api, mode, len(gpu), "GPU ms p50/p95/p99", np.percentile(gpu, [50, 95, 99]),
                  "median batch wall ms/pass", np.median([r["wall_ms"] for r in selected]))


if __name__ == "__main__":
    main()
