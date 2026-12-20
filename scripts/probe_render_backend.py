"""Offscreen depth/stencil smoke test. Install wgpu==0.33.0 in a development venv."""

import argparse
import struct

import wgpu


SHADER = """
@vertex fn vs(@location(0) pos: vec3f) -> @builtin(position) vec4f {
    return vec4f(pos, 1.0);
}
@fragment fn terrain() -> @location(0) vec4f { return vec4f(0, 1, 0, 1); }
@fragment fn player() -> @location(0) vec4f { return vec4f(0, 0, 1, 1); }
@fragment fn hidden() -> @location(0) vec4f { return vec4f(1, 0, 0, 1); }
"""


def probe(device):
    size = (64, 64, 1)
    color = device.create_texture(size=size, format="rgba8unorm",
                                  usage=wgpu.TextureUsage.RENDER_ATTACHMENT | wgpu.TextureUsage.COPY_SRC)
    depth = device.create_texture(size=size, format="depth24plus-stencil8",
                                  usage=wgpu.TextureUsage.RENDER_ATTACHMENT)
    shader = device.create_shader_module(code=SHADER)
    # Terrain covers the left half. A farther player crosses its right edge.
    vertices = [(x, y, z) for w, h, z, dx in [(0.5, 1, 0.25, -0.5), (0.5, 0.5, 0.75, 0)]
                for x, y in [(dx-w, -h), (dx+w, -h), (dx-w, h), (dx+w, h)]]
    buffer = device.create_buffer_with_data(
        data=b"".join(struct.pack("<3f", *v) for v in vertices), usage=wgpu.BufferUsage.VERTEX)

    def pipeline(fragment, compare, write_depth, stencil="always", op="keep", color_mask=15):
        face = dict(compare=stencil, pass_op=op)
        return device.create_render_pipeline(
            layout="auto", primitive=dict(topology="triangle-strip"),
            vertex=dict(module=shader, entry_point="vs", buffers=[dict(array_stride=12,
                        attributes=[dict(format="float32x3", offset=0, shader_location=0)])]),
            depth_stencil=dict(format=depth.format, depth_compare=compare, depth_write_enabled=write_depth,
                               stencil_front=face, stencil_back=face),
            fragment=dict(module=shader, entry_point=fragment,
                          targets=[dict(format=color.format, write_mask=color_mask)]))

    encoder = device.create_command_encoder()
    render = encoder.begin_render_pass(
        color_attachments=[dict(view=color.create_view(), load_op="clear", store_op="store",
                                clear_value=(0, 0, 0, 1))],
        depth_stencil_attachment=dict(view=depth.create_view(), depth_clear_value=1,
                                      depth_load_op="clear", depth_store_op="store",
                                      stencil_clear_value=0, stencil_load_op="clear", stencil_store_op="store"))
    render.set_vertex_buffer(0, buffer)
    render.set_stencil_reference(1)
    for state, start in [
        (pipeline("terrain", "less", True), 0),
        (pipeline("player", "greater", False, op="replace", color_mask=0), 4),
        (pipeline("player", "less", True), 4),
        (pipeline("hidden", "always", False, stencil="equal", op="zero"), 4),
        # A second pass must find no surviving mask bits.
        (pipeline("terrain", "always", False, stencil="equal"), 4),
    ]:
        render.set_pipeline(state)
        render.draw(4, 1, start, 0)
    render.end()
    device.queue.submit([encoder.finish()])
    rgba = bytes(device.queue.read_texture(dict(texture=color), dict(bytes_per_row=256), size))
    for y in range(64):
        for x in range(64):
            if 16 <= x < 48 and 16 <= y < 48:
                expected = (255, 0, 0, 255) if x < 32 else (0, 0, 255, 255)
            else:
                expected = (0, 255, 0, 255) if x < 32 else (0, 0, 0, 255)
            offset = 4 * (64 * y + x)
            if rgba[offset:offset + 4] != bytes(expected):
                raise RuntimeError(f"Wrong color at ({x}, {y}), expected {expected}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("backend", choices=("Vulkan", "Metal", "D3D12", "OpenGL"))
    backend = parser.parse_args().backend
    adapters = [a for a in wgpu.gpu.enumerate_adapters_sync()
                if a.info["backend_type"] == backend and a.info["adapter_type"] != "CPU"]
    if not adapters:
        parser.error(f"No {backend} hardware adapter found")
    for adapter in adapters:
        device = adapter.request_device_sync()
        try:
            probe(device)
            print(f"{backend} on {adapter.info['device']} passed all 4096 pixels")
        finally:
            device.destroy()
