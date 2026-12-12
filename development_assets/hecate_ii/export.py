"""Export the supplied Blockbench 5 free mesh using Blender's bundled Python.

Run from any directory. The model is read-only, and all UVs belong to the FMUR export.
"""

import hashlib
import json
from pathlib import Path
import struct
import zlib

import numpy as np


SOURCE = Path(__file__).with_name('PGM Hecate II.bbmodel')
ROOT = SOURCE.parents[2]
ASSETS = ROOT / 'src/main/resources/assets/flansmod'
PREVIEW = ROOT / 'build/hecate-ii-check'
SIZE = 2048
PAD = 3
TEXELS = 5.5
SCALE = 0.20
OFFSET = [91, 30, 0]
WOOD_COLORS = np.array([
    [67, 40, 27], [85, 49, 30], [102, 60, 36], [120, 73, 45],
    [137, 86, 53], [155, 102, 65], [171, 119, 78],
])
# Hard pixel runs with stepped edges, asymmetric grain, and a darker lower edge.
WOOD_ROWS = (
    '333345555544455555544455554444333333',
    '344455566554455665544455555444444333',
    '344444555544444455555555544444334433',
    '333444433333344444444333333444444433',
    '222333344444444433333333444433333222',
    '333344443333344455554444333333444433',
    '344444332223333444444333222333344433',
    '333333221111233333322111122333333222',
    '223333332222233332211001122333432222',
    '333344443333333333322111233344443332',
    '334444444333333444433222333333333322',
    '223333333322223333333333222332222211',
    '222233333322223333332222233333222211',
    '112222222221112222222221122222221111',
    '011111111122111111111111111111111100',
)
WOOD = WOOD_COLORS[np.array([[int(pixel) for pixel in row] for row in WOOD_ROWS])]


def png(path, image):
    def chunk(tag, data):
        return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data))

    height, width, channels = image.shape
    rows = b''.join(b'\0' + row.tobytes() for row in image)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack(
        '>IIBBBBB', width, height, 8, {3: 2, 4: 6}[channels], 0, 0, 0))
        + chunk(b'IDAT', zlib.compress(rows, 8)) + chunk(b'IEND', b''))


def rotation(degrees):
    a, b, c = np.radians(degrees)
    x, y, z = np.sin([a, b, c])
    cx, cy, cz = np.cos([a, b, c])
    # Blockbench's free Mesh creates a Three.Mesh with the default XYZ Euler order.
    return (np.array([[1, 0, 0], [0, cx, -x], [0, x, cx]])
            @ np.array([[cy, 0, y], [0, 1, 0], [-y, 0, cy]])
            @ np.array([[cz, -z, 0], [z, cz, 0], [0, 0, 1]]))


def opposite(a, b, c, d):
    edge = b - a
    length = edge @ edge
    return length > 0 and ((edge @ (c - a)) / length * edge - (c - a)) @ (d - b) > 0


def triangles(source):
    assert all(not any(group['rotation']) for group in source['groups'])
    group_names = {group['uuid']: group['name'] for group in source['groups']}
    moving = {}

    def find_parts(nodes, part='body'):
        for node in nodes:
            if isinstance(node, str):
                moving[node] = part
            else:
                name = group_names[node['uuid']]
                find_parts(node['children'], {'Bolt': 'bolt', 'Magazine': 'magazine'}.get(name, part))

    find_parts(source['outliner'])
    for index, element in enumerate(source['elements']):
        part = moving[element['uuid']]
        # Use the supplied hidden magazine as the in-game reload part.
        if not element['export'] or (not element['visibility'] and part != 'magazine'):
            continue
        matrix = rotation(element['rotation'])
        local = {key: np.array(vertex) for key, vertex in element['vertices'].items()}
        for face in element['faces'].values():
            points = np.array([local[key] for key in face['vertices']])
            if len(points) < 3:
                continue
            if len(points) == 4:
                # Match Blockbench's quad ordering and diagonal, including nonplanar quads.
                a, b, c, d = points
                if opposite(b, c, a, d):
                    points = points[[2, 0, 1, 3]]
                elif opposite(a, b, c, d):
                    points = points[[0, 2, 1, 3]]
            world = points @ matrix.T + element['origin']
            # Length, up and across in texture space. This is a proper rotation.
            world = world[:, [1, 2, 0]]
            for end in range(2, len(world)):
                p = world[[0, end - 1, end]]
                normal = np.cross(p[1] - p[0], p[2] - p[0])
                area = np.linalg.norm(normal)
                if area > 1e-8:
                    yield part, index, p, normal / area


def material(index, p, normal):
    x, y, z = p.T
    grain = 0.7*np.sin(0.35*x + 0.57*y + 0.31*z) + 0.3*np.sin(1.2*x + 0.9*y - 0.4*z)
    fleck = np.sin(38.1*x + 12.7*y) * np.sin(19.4*y - 26.7*z)
    if index in (48, 54):
        if index == 48:
            along, across = (x + 137.6) / 34, (-2 - y) / 14
        else:
            along, across = (-6.6 - y) / 18.4, (-85.58 - x) / 16.52
        rows, columns = WOOD.shape[:2]
        sample_x = np.floor(columns*np.clip(along, 0, 0.999)).astype(int)
        sample_y = np.floor(rows*np.clip(across, 0, 0.999)).astype(int)
        wood = WOOD[sample_y, sample_x].copy()
        if index == 48:
            heel = x < -134.9
            wood[heel] = np.array([27, 29, 29]) + fleck[heel, None]*1.4
        return wood

    if index == 14:
        return np.broadcast_to([10, 11, 13], (len(p), 3))
    if index == 47:
        ribs = 2.0 * np.maximum(0, np.sin(7.1*y))**5
        rubber = np.clip((-148.0 - x) * 1.2, 0, 1)
        metal = np.array([50, 52, 52])
        pad = np.array([27, 29, 29]) - ribs[:, None]
        return metal + rubber[:, None] * (pad - metal) + fleck[:, None]

    # Midtones sampled from the NTW-20 barrel/brake and AKM's steel tiles.
    if index == 77:
        base = np.array([77, 80, 80])
    elif index in (13, 49, 50, 51, 52, 53):
        base = np.array([58, 62, 62])
    elif index in (4, 6, 7, 8, 55, 56, 64, 65):
        base = np.array([36, 38, 37])
    elif index in (0, 1, 2, 3, 68, 71, 78):
        base = np.array([43, 44, 44])
    else:
        base = np.array([50, 52, 52])
    worn = np.maximum(0, np.sin(11.7*x + 4.65*y) * np.sin(0.28*x + 1.58*z) - 0.88)
    bevel = 7.0 * (1 - np.max(np.abs(normal))) + 4.0 * max(0, normal[1])
    return base + (2.6*grain + fleck + 21.0*worn + bevel)[:, None]


def atlas_and_mesh(surfaces):
    tiles = []
    for part, index, p, normal in surfaces:
        edges = np.roll(p, -1, axis=0) - p
        edge = edges[np.argmax(np.linalg.norm(edges, axis=1))]
        u = edge / np.linalg.norm(edge)
        v = np.cross(normal, u)
        origin = p[0] + np.min((p - p[0]) @ u)*u + np.min((p - p[0]) @ v)*v
        uv = np.column_stack(((p - origin) @ u, (p - origin) @ v)) * TEXELS + PAD + 0.5
        width, height = np.ceil(uv.max(axis=0) + PAD + 0.5).astype(int)
        tiles.append((height, width, part, index, p, normal, uv, origin, u, v))

    atlas = np.full((SIZE, SIZE, 3), (46, 48, 50), dtype=np.uint8)
    x = y = row_height = 0
    packed = {key: [] for key in ('body', 'bolt', 'magazine')}
    for height, width, part, index, p, normal, uv, origin, u, v in sorted(tiles, key=lambda t: -t[0]):
        if x + width > SIZE:
            x, y, row_height = 0, y + row_height, 0
        assert y + height <= SIZE, 'Texture atlas overflow'
        gy, gx = np.indices((height, width), dtype=float)
        sample = origin + ((gx.ravel() - PAD)[:, None]*u + (gy.ravel() - PAD)[:, None]*v) / TEXELS
        atlas[y:y + height, x:x + width] = np.uint8(np.clip(
            material(index, sample, normal).reshape(height, width, 3), 0, 255))
        packed[part].append((p, (uv + [x, y]) / SIZE, normal))
        x += width
        row_height = max(row_height, height)
    return atlas, packed


def render(atlas, mesh, eye, width, height, tilt=0, border=2):
    forward = np.array(eye, dtype=float)
    forward /= np.linalg.norm(forward)
    across = np.cross([0, 1, 0], forward)
    across /= np.linalg.norm(across)
    up = np.cross(forward, across)
    screen = np.array([across*np.cos(tilt) + up*np.sin(tilt), across*np.sin(tilt) - up*np.cos(tilt)])
    vertices = np.concatenate([p for p, _, _ in mesh])
    xy = vertices @ screen.T
    low, high = xy.min(axis=0), xy.max(axis=0)
    scale = min((width - 2*border) / (high[0] - low[0]), (height - 2*border) / (high[1] - low[1]))
    offset = np.array([width, height]) / 2 - (low + high) / 2 * scale
    image = np.zeros((height, width, 4), dtype=np.uint8)
    depth = np.full((height, width), -np.inf)
    for p, uv, normal in mesh:
        if normal @ forward <= 0:
            continue
        a, b, c = p @ screen.T * scale + offset
        x0, y0 = np.floor(np.min([a, b, c], axis=0)).astype(int)
        x1, y1 = np.ceil(np.max([a, b, c], axis=0)).astype(int)
        gy, gx = np.mgrid[y0:y1, x0:x1]
        ab, ac = b - a, c - a
        area = ab[0]*ac[1] - ab[1]*ac[0]
        if abs(area) < 1e-10:
            continue
        bx, by = gx + 0.5 - a[0], gy + 0.5 - a[1]
        wb, wc = (ac[1]*bx - ac[0]*by)/area, (ab[0]*by - ab[1]*bx)/area
        wa = 1 - wb - wc
        z = np.stack([wa, wb, wc], axis=-1) @ (p @ forward)
        keep = (wa >= 0) & (wb >= 0) & (wc >= 0) & (z > depth[gy, gx])
        coords = np.uint16(np.stack([wa[keep], wb[keep], wc[keep]], axis=-1) @ uv * SIZE)
        light = 0.81 + 0.35 * max(0, normal @ [0.24, 0.86, 0.39 * np.sign(eye[2])])
        depth[gy[keep], gx[keep]] = z[keep]
        image[gy[keep], gx[keep], :3] = np.uint8(np.clip(atlas[coords[:, 1], coords[:, 0]]*light, 0, 255))
        image[gy[keep], gx[keep], 3] = 255
    return image


def main():
    original = SOURCE.read_bytes()
    assert hashlib.sha256(original).hexdigest() == '6aeb3df2a0910fe3265a49654533c644ac87fa98abf2817e9357cc0ad15963cc'
    atlas, parts = atlas_and_mesh(triangles(json.loads(original)))
    png(ASSETS / 'skins/PGMHecateII.png', atlas)
    with (ASSETS / 'models/pgm_hecate_ii.bin').open('wb') as output:
        output.write(struct.pack('>I', 0x50474D32))
        for part in parts.values():
            output.write(struct.pack('>I', len(part)))
            for p, uv, _ in part:
                tmt = (p + OFFSET) * SCALE
                output.write(np.column_stack((tmt, uv)).astype('>f4').tobytes())

    mesh = [triangle for part in parts.values() for triangle in part]
    PREVIEW.mkdir(parents=True, exist_ok=True)
    for name, eye in [('profile', (0, 0.05, 1)), ('three-quarter', (0.38, 0.44, -1))]:
        png(PREVIEW / (name + '.png'), render(atlas, mesh, eye, 1040, 300, border=18))
    large = render(atlas, mesh, (0.10, 0.4, -1), 64, 64, tilt=0.76, border=4)
    tiles = large.reshape(32, 2, 32, 2, 4).transpose(0, 2, 1, 3, 4)
    solid = tiles[..., 3] != 0
    count = solid.sum(axis=(2, 3))
    colors = tiles[..., :3].sum(axis=(2, 3)) / np.maximum(1, count[..., None])
    filled = count > 0
    outline = (np.roll(filled, 1, axis=0) | np.roll(filled, -1, axis=0)
               | np.roll(filled, 1, axis=1) | np.roll(filled, -1, axis=1)) & ~filled
    sprite = np.minimum(np.around(colors * 1.40 / 8) * 8, 255)
    sprite[outline] = [15, 16, 17]
    icon = np.dstack((sprite, np.where(filled | outline, 255, 0)))
    png(ASSETS / 'textures/items/PGMHecateII.png', icon.astype(np.uint8))
    print(f'Exported {len(mesh)} triangles')


if __name__ == '__main__':
    main()
