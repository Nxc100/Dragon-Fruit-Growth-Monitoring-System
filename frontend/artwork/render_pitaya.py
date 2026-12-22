"""Render the login still life using bpy 4.3. Run with the output PNG path."""
import math
import random
import sys
from pathlib import Path

import bpy
from mathutils import Quaternion, Vector

TAU = math.tau
rng = random.Random(39)


def srgb(hex_value):
    color = [int(hex_value[index:index + 2], 16) / 255 for index in (0, 2, 4)]
    return tuple((value / 12.92 if value < 0.04045 else ((value + 0.055) / 1.055) ** 2.4)
                 for value in color) + (1.0,)


def blend(a, b, amount):
    return tuple(x * (1 - amount) + y * amount for x, y in zip(a, b))


def material(name, colors, roughness, noise_scale, bump=0.0, subsurface=0.0):
    result = bpy.data.materials.new(name)
    result.diffuse_color = srgb(colors[0]) if colors else (1, 1, 1, 1)
    result.use_nodes = True
    nodes, links = result.node_tree.nodes, result.node_tree.links
    shader = nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value = roughness
    shader.inputs['Subsurface Weight'].default_value = subsurface
    noise = nodes.new('ShaderNodeTexNoise')
    noise.inputs['Scale'].default_value = noise_scale
    noise.inputs['Detail'].default_value = 3
    coords = nodes.new('ShaderNodeTexCoord')
    links.new(coords.outputs['Object'], noise.inputs['Vector'])
    if colors:
        color = nodes.new('ShaderNodeValToRGB')
        for point, value in zip(color.color_ramp.elements, colors):
            point.color = srgb(value)
        links.new(noise.outputs['Fac'], color.inputs[0])
        links.new(color.outputs[0], shader.inputs['Base Color'])
    else:
        colors_node = nodes.new('ShaderNodeVertexColor')
        colors_node.layer_name = 'Tint'
        links.new(colors_node.outputs['Color'], shader.inputs['Base Color'])
    if bump:
        texture = nodes.new('ShaderNodeBump')
        texture.inputs['Strength'].default_value = .35
        texture.inputs['Distance'].default_value = bump
        links.new(noise.outputs['Fac'], texture.inputs['Height'])
        links.new(texture.outputs[0], shader.inputs['Normal'])
    return result


def mesh(name, vertices, faces, surface, colors=None):
    data = bpy.data.meshes.new(name)
    data.from_pydata(vertices, [], faces)
    data.update()
    obj = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(obj)
    data.materials.append(surface)
    for face in data.polygons:
        face.use_smooth = True
    if colors:
        tint = data.color_attributes.new(name='Tint', type='FLOAT_COLOR', domain='POINT')
        for value, color in zip(tint.data, colors):
            value.color = color
    return obj


def strips(rows, columns, closed=False):
    faces = []
    for row in range(rows - 1):
        for col in range(columns if closed else columns - 1):
            nxt = (col + 1) % columns
            faces.append((row * columns + col, (row + 1) * columns + col,
                          (row + 1) * columns + nxt, row * columns + nxt))
    return faces


def rind_point(polar, angle):
    z = math.cos(polar)
    radial = math.sin(polar) * (1.03 - .13 * z)
    variation = 1 + .02 * math.sin(5 * angle + z * 5) + .012 * math.cos(9 * angle - z * 6)
    return Vector((.80 * radial * math.cos(angle) * variation,
                   .78 * radial * math.sin(angle) * variation, 1.04 * z))


def whole_fruit():
    obj = bpy.data.objects.new('Whole pitaya', None)
    bpy.context.collection.objects.link(obj)
    obj.location = (-.64, .33, .05)
    obj.rotation_euler = (.20, -.32, -.22)
    skin = material('Fine-mottled crimson rind', ('86113c', 'f65085'), .37, 36, .027, .035)
    vertices = [rind_point(i / 48 * math.pi, j / 72 * TAU) for i in range(49) for j in range(72)]
    mesh('Tapered rind', vertices, strips(49, 72, True), skin).parent = obj
    bracts = material('Magenta to living green', None, .43, 51, .014, .025)
    pink, rose, lime, green = [srgb(color) for color in ('ac2054', 'fc6583', '91ba44', '3d752a')]
    for row, (base, count, reach, width) in enumerate(((2.65, 5, .68, .23), (2.15, 7, .76, .32),
                                                        (1.58, 7, .73, .33), (1.06, 6, .61, .36),
                                                        (.53, 5, .47, .48))):
        for idx in range(count):
            anchor = base + rng.uniform(-.075, .075)
            angle = (idx + row * .39) / count * TAU + rng.uniform(-.11, .11)
            length = reach * rng.uniform(.83, 1.17)
            bend = rng.uniform(-.22, .22)
            lift = rng.uniform(.13, .28) + row * .039
            points, colors = [], []
            for i in range(23):
                t = i / 22
                half_width = width * (0.13 + .87 * math.sin(math.pi * t ** .48)) * (1 - t) ** .60
                polar = max(.035, anchor - length * t)
                for j in range(13):
                    across = 2 * j / 12 - 1
                    azimuth = angle + bend * t + across * max(.006, half_width)
                    point = rind_point(polar, azimuth)
                    normal = Vector((math.cos(azimuth) * math.sin(polar), math.sin(azimuth) * math.sin(polar), math.cos(polar)))
                    ridge = (1 - across ** 2) * math.sin(math.pi * t) * .053
                    peel = lift * t ** 2.1 + ridge - .027 + abs(across) ** 2 * .047 * t
                    points.append(point + normal * peel)
                    shade = min(1, .65 * t + .23 * (1 - abs(across)))
                    blush = blend(pink, rose, shade)
                    tip = blend(lime, green, min(1, t * .72 + abs(across) * .25))
                    threshold = max(0.0, min(1.0, (t - .53 + across ** 2 * .11) * 3.4))
                    colors.append(blend(blush, tip, threshold))
            leaf = mesh('Curved peel bract', points, [f[::-1] for f in strips(23, 13)], bracts, colors)
            thick = leaf.modifiers.new('Fleshy edge', 'SOLIDIFY')
            thick.thickness = .012
            leaf.parent = obj
    return obj


def cut_fruit():
    obj = bpy.data.objects.new('Pitaya cross section', None)
    bpy.context.collection.objects.link(obj)
    obj.location = (.67, -.87, -.37)
    obj.rotation_mode = 'QUATERNION'
    obj.rotation_quaternion = Vector((.12, -.87, .47)).to_track_quat('Z', 'Y') @ Quaternion((0, 0, 1), -.34)
    white = material('Ivory flesh', ('ddc5b0', 'fff7e3'), .59, 93, .012, .08)
    pink = material('Cut red rind', None, .43, 108, .018, .025)
    seeds = material('Dark glossy seeds', ('131c16', '432a24'), .31, 52)
    skin, magenta, light = [srgb(color) for color in ('a21946', 'da326a', 'ff9db0')]

    def shape(angle):
        return 1 + .022 * math.sin(5 * angle + .4) + .012 * math.sin(9 * angle)

    def points(profile):
        return [(radius * shape(angle) * math.cos(angle), .92 * radius * shape(angle) * math.sin(angle), depth)
                for radius, depth in profile for angle in (k * TAU / 128 for k in range(128))]

    rim = ((.02, -.66), (.39, -.62), (.63, -.49), (.77, -.30), (.83, -.09),
           (.842, -.016), (.830, .031), (.815, .049), (.789, .054), (.768, .048))
    rim_colors = [skin, skin, skin, skin, skin, skin, magenta, magenta, light, light]
    mesh('Continuous pink peel', points(rim), [f[::-1] for f in strips(len(rim), 128, True)], pink,
         [tint for tint in rim_colors for _ in range(128)]).parent = obj
    face = [(.001, .065), (.25, .064), (.5, .061), (.70, .055), (.773, .048)]
    mesh('Slightly domed flesh', points(face), strips(len(face), 128, True), white).parent = obj
    verts, faces = [], []
    for i in range(219):
        radius = .744 * math.sqrt((i + rng.uniform(0, 1)) / 219)
        angle = i * 2.399963 + rng.uniform(-.12, .12)
        xy = (radius * math.cos(angle), .92 * radius * math.sin(angle))
        z = .064 - .016 * (radius / .78) ** 2
        rotation = rng.random() * TAU
        size = rng.uniform(.011, .022)
        first = len(verts)
        for ring in range(7):
            latitude = ring / 6 * math.pi
            for j in range(9):
                a = j * TAU / 9
                dx, dy = size * math.sin(latitude) * math.cos(a), size * .54 * math.sin(latitude) * math.sin(a)
                verts.append((xy[0] + dx * math.cos(rotation) - dy * math.sin(rotation),
                              xy[1] + dx * math.sin(rotation) + dy * math.cos(rotation), z + .006 * math.cos(latitude)))
        faces.extend(tuple(index + first for index in face) for face in strips(7, 9, True))
    mesh('Scattered individual seeds', verts, faces, seeds).parent = obj
    return obj


def aim(obj, target):
    obj.rotation_euler = (Vector(target) - obj.location).to_track_quat('-Z', 'Y').to_euler()


def place_on_stone(fruit, surface_z):
    bpy.context.view_layer.update()
    lowest = min((child.matrix_world @ vertex.co).z
                 for child in fruit.children for vertex in child.data.vertices)
    fruit.location.z += surface_z - lowest - .009


def softbox(name, location, target, power, tint, width, height):
    data = bpy.data.lights.new(name, 'AREA')
    data.energy = power
    data.color = tint
    data.shape = 'RECTANGLE'
    data.size, data.size_y = width, height
    obj = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(obj)
    obj.location = location
    aim(obj, target)


def render(output):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.world = bpy.data.worlds.new('Forest studio ambient')
    scene.world.use_nodes = True
    world = scene.world.node_tree.nodes.get('Background')
    world.inputs[0].default_value = (.065, .107, .085, 1)
    world.inputs[1].default_value = .42
    studio = material('Matte deep-green stage', ('15281e', '2d4c36'), .84, 2, .018)
    stone = material('Honed moss stone', ('1b342b', '35503c'), .67, 12, .029)
    bpy.ops.mesh.primitive_plane_add(size=200, location=(0, 0, -1.27))
    bpy.context.object.data.materials.append(studio)
    bpy.ops.mesh.primitive_cylinder_add(vertices=160, radius=1.93, depth=.217, location=(-.04, -.08, -1.149))
    table = bpy.context.object
    table.scale.y = .88
    table.data.materials.append(stone)
    bevel = table.modifiers.new('Honed rim', 'BEVEL')
    bevel.width = .062
    bevel.segments = 5
    table.modifiers.new('Weighted stone normals', 'WEIGHTED_NORMAL')
    for face in table.data.polygons:
        face.use_smooth = True
    place_on_stone(whole_fruit(), -1.041)
    place_on_stone(cut_fruit(), -1.041)
    softbox('Warm broad key', (-3.2, -4.4, 5.3), (-.2, -.1, -.3), 730, (1, .86, .75), 3, 2.5)
    softbox('Cool soft fill', (3.5, -2.8, 1.6), (0, 0, -.33), 142, (.72, .90, 1), 2.4, 3.5)
    softbox('Green edge light', (-.7, 2.1, 3.6), (-.3, .15, .1), 620, (.74, 1, .75), 2.25, .8)
    bpy.ops.object.camera_add(location=(3.45, -8.5, 3.90))
    scene.camera = bpy.context.object
    aim(scene.camera, (.0, 0, -.04))
    scene.camera.data.type = 'ORTHO'
    scene.camera.data.ortho_scale = 4.45
    scene.render.engine = 'CYCLES'
    scene.cycles.samples = 32
    scene.cycles.use_denoising = True
    scene.cycles.denoising_input_passes = 'RGB'
    scene.cycles.use_auto_tile = True
    scene.cycles.tile_size = 512
    scene.render.threads_mode = 'FIXED'
    scene.render.threads = 8
    scene.render.resolution_x = 1080
    scene.render.resolution_y = 1000
    scene.render.resolution_percentage = 55 if '--draft' in sys.argv else 100
    scene.view_settings.view_transform = 'AgX'
    scene.view_settings.look = 'AgX - Medium High Contrast'
    scene.render.image_settings.file_format = 'PNG'
    scene.render.filepath = str(output)
    bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    render(Path(sys.argv[1]).resolve())
