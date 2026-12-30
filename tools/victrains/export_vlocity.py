r"""Convert the supplied Blender VLocity to MTR OBJ resources.

Run with Blender 3.6 LTS (the source file version):
  blender --background --disable-autoexec --python export_vlocity.py -- \
    --source /input/source/Vline\ Sketchfab.blend --output /pack/assets/mtr/vline_vlocity \
    --previews /output/previews

The input is never saved. Mesh evaluation preserves parent inverses, mirrors,
negative scales and UVs. The authored cab/interior is included, not replaced.
"""
import argparse
import hashlib
import json
import math
from pathlib import Path
import shutil
import struct
import sys
import zlib

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from scale_vlocity import BODY_SCALE, RAIL_HEAD_Y, RAIL_Y_OFFSET, SOURCE_TREAD_Y, body_point, scale_geometry, scale_door, scale_display, translate_geometry
from vlocity_cab import MATERIALS as CAB_MATERIALS, remodel as remodel_cab, write_atlas as write_cab_atlas


RAIL_HEAD_CENTRE = 0.7516915
SOURCE_TREAD_CENTRE = (0.67181 + 0.77524) / 2
BOGIE_LATERAL_SCALE = RAIL_HEAD_CENTRE / SOURCE_TREAD_CENTRE
AXES = Matrix(((0, -1, 0, 0), (0, 0, 1, 0), (-1, 0, 0, 0), (0, 0, 0, 1)))
TEXTURES = {
    'exterior': ('exterior_BaseColor.png', 'exterior.png'),
    'exterior_middle': ('exterior_middle.png', 'exterior_middle.png'),
    'interior': ('interior_BaseColor.png', 'interior.png'),
    'interior_middle': ('interior_middle_BaseColor.png', 'interior_middle.png'),
}
SOLID_MATERIALS = {
    **CAB_MATERIALS,
    'glass': (80, 112, 125, 40),
    'black': (3, 3, 3, 255),
    'head_light': (255, 245, 218, 255),
    'tail_light': (255, 20, 16, 255),
    'saloon_light': (255, 252, 238, 255),
}


def png_rgba(path, rgba):
    """An exact solid-color material swatch; no alteration to supplied textures."""
    def chunk(name, payload):
        return struct.pack('>I', len(payload)) + name + payload + struct.pack('>I', zlib.crc32(name + payload) & 0xffffffff)
    raw = b'\0' + bytes(rgba)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 1, 1, 8, 6, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b''))


def bbox(points):
    return [[min(p[i] for p in points) for i in range(3)], [max(p[i] for p in points) for i in range(3)]]


def material_name(obj, mat):
    if obj.name.startswith('light_red'):
        return 'tail_light'
    if obj.name.startswith('light_forward'):
        return 'head_light'
    if obj.name.startswith('interior_lights'):
        return 'saloon_light'
    if mat and mat.name.startswith('windows'):
        return 'glass'
    return mat.name if mat and mat.name in TEXTURES else 'black'


def group_name(obj):
    name = obj.name.split('.')[0]
    return {
        'exterior': 'body', 'exterior_middle': 'body', 'exterior_mirror': 'body_detail',
        'interior': 'interior', 'interior_middle': 'interior_middle',
        'chair': 'seats', 'chairs': 'seats', 'windows': 'glass',
        'interior_lights': 'saloon_lights', 'light_forward': 'head_lights',
        'light_red': 'tail_lights',
    }.get(name, name)


def stage_for(group):
    if group == 'glass' or group.startswith('window_'):
        # MTR's ordinary translucent OBJ pass writes depth before buffered signal
        # lamps finish drawing. The glowing translucent pass still depth-tests
        # against solid geometry, but does not write depth: lamps remain visible
        # through both fixed panes and moving door windows. Keep the subtle alpha
        # tint in glass.png; this stage does not make the panes opaque.
        return 'ALWAYS_ON_LIGHT'
    if group in ('head_lights', 'tail_lights', 'saloon_lights'):
        return 'LIGHT'
    if group.startswith('interior') or group in ('seats', 'station_board_backings'):
        return 'INTERIOR'
    return 'EXTERIOR'


def evaluate_object(obj, transform, depsgraph, lateral_scale=1.0, wheel_center=False):
    evaluated = obj.evaluated_get(depsgraph)
    mesh = evaluated.to_mesh()
    mesh.calc_loop_triangles()
    mesh.calc_normals_split()
    matrix = transform @ obj.matrix_world
    # Recenter the negligible +/-5 mm modeling offset of each axle before gauge alignment.
    recenter = (AXES @ obj.matrix_world.translation).x if wheel_center else 0
    scale = Matrix.Diagonal((lateral_scale, 1, 1, 1))
    matrix = scale @ Matrix.Translation(Vector((-recenter, 0, 0))) @ matrix
    normals = matrix.to_3x3().inverted().transposed()
    flipped = matrix.to_3x3().determinant() < 0
    positions = [tuple(matrix @ vertex.co) for vertex in mesh.vertices]
    uv_layer = mesh.uv_layers.active.data if mesh.uv_layers.active else None
    faces = []
    for tri in mesh.loop_triangles:
        corners = []
        for loop_index in tri.loops:
            loop = mesh.loops[loop_index]
            uv = tuple(uv_layer[loop_index].uv) if uv_layer else (0.5, 0.5)
            normal = tuple((normals @ loop.normal).normalized())
            corners.append((loop.vertex_index, uv, normal))
        if flipped:
            corners.reverse()
        mat = mesh.materials[tri.material_index] if tri.material_index < len(mesh.materials) else None
        faces.append((material_name(obj, mat), corners))
    evaluated.to_mesh_clear()
    return {'group': group_name(obj), 'positions': positions, 'faces': faces, 'source': obj.name}


def add_box(parts, group, center, size, material='black'):
    cx, cy, cz = center
    sx, sy, sz = (v / 2 for v in size)
    vertices = [(cx + x * sx, cy + y * sy, cz + z * sz) for x, y, z in
                [(-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),(-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]]
    quads = [(0,3,2,1),(4,5,6,7),(0,4,7,3),(1,2,6,5),(0,1,5,4),(3,7,6,2)]
    faces=[]
    for q in quads:
        normal=tuple((Vector(vertices[q[1]])-Vector(vertices[q[0]])).cross(Vector(vertices[q[2]])-Vector(vertices[q[0]])).normalized())
        for ids in ((q[0],q[1],q[2]),(q[0],q[2],q[3])):
            faces.append((material, [(i,(0.5,0.5),normal) for i in ids]))
    parts.append({'group':group,'positions':vertices,'faces':faces,'source':'added display housing'})


def merge_parts(parts):
    """Keep each OBJ group contiguous; some loaders replace repeated group names."""
    groups={}
    for part in parts:
        target=groups.setdefault(part['group'],{'group':part['group'],'positions':[],'faces':[],'source':[]})
        offset=len(target['positions']);target['positions'].extend(part['positions'])
        target['faces'].extend((mat,[(vi+offset,uv,n) for vi,uv,n in corners]) for mat,corners in part['faces'])
        if part['source'] not in target['source']:target['source'].append(part['source'])
    for target in groups.values():target['source']=', '.join(target['source'])
    return list(groups.values())


def component_vertices(part, seed):
    """Return a complete authored mesh island, never a spatially cut selection."""
    links=[set() for _ in part['positions']]
    for _,corners in part['faces']:
        ids=[corner[0] for corner in corners]
        for index in ids:links[index].update(ids)
    found={seed};pending=[seed]
    while pending:
        for other in links[pending.pop()]-found:
            found.add(other);pending.append(other)
    return sorted(found)


def compact_part(part, faces):
    """Retain positions/UVs/normals exactly while removing unused vertex slots."""
    ids=sorted({vi for _,corners in faces for vi,_,_ in corners})
    mapping={old:new for new,old in enumerate(ids)}
    return {**part,'positions':[part['positions'][i] for i in ids],
            'faces':[(material,[(mapping[vi],uv,normal) for vi,uv,normal in corners]) for material,corners in faces]}


def reuse_roof_pids(parts, kind):
    """Reshape the source roof PIDs and expose both existing faces.

    These are independent islands of the supplied interior mesh, identified by
    evaluated vertex index and checked against their measured dimensions. Their
    lateral/longitudinal centres and roof contact heights stay unchanged. The
    wider, shallower cream bezel keeps its original UVs. A slim central bracket
    suspends it just below the adjacent roof lights, without cutting the lights.
    """
    # The nearby cab-vestibule island 4816 is a KEEP CLEAR sign, not a PID.
    # Leave it untouched along with every other source interior component.
    source,seeds=('interior',(4812,)) if kind=='cab' else ('interior.001',(1714,))
    part=next(p for p in parts if p['source']==source)
    selected=set();housings=[];displays=[]
    for number,seed in enumerate(seeds,1):
        indices=component_vertices(part,seed);island=set(indices)
        source_bounds=bbox([part['positions'][i] for i in indices])
        lo,hi=source_bounds;dimensions=[hi[i]-lo[i] for i in range(3)]
        if len(indices)!=8 or not (.68<dimensions[0]<.74 and .09<dimensions[1]<.12 and .06<dimensions[2]<.09):
            raise ValueError(f'Original roof PID component changed: {source}, vertex {seed}, {source_bounds}')
        selected.update(island)
        housing=compact_part({**part,'group':f'interior_pid_{number}'},
                             [(material,corners) for material,corners in part['faces'] if corners[0][0] in island])
        # The original light strips start at X=+/-0.39985. A wider screen must
        # hang below them, with a narrow bracket retaining the roof attachment.
        width=.94;height=.20
        scale=(width/dimensions[0],height/dimensions[1],1.)
        anchor=((lo[0]+hi[0])/2,hi[1],(lo[2]+hi[2])/2)
        light_bottom=min(p[1] for light in parts if light['group']=='saloon_lights'
                         for p in light['positions'] if .39<abs(p[0])<.61)
        housing_anchor=(anchor[0],min(anchor[1],light_bottom-.01),anchor[2])
        housing['positions']=[tuple(housing_anchor[i]+(p[i]-anchor[i])*scale[i] for i in range(3)) for p in housing['positions']]
        housing['faces']=[(material,[(vi,uv,tuple(Vector(tuple(n[i]/scale[i] for i in range(3))).normalized())) for vi,uv,n in corners])
                          for material,corners in housing['faces']]
        housing_bounds=bbox(housing['positions']);housings.append(housing)
        metadata={'housing_group':housing['group'],'source_object':source,'source_component_seed':seed,
                  'source_vertex_indices':indices,'source_bounds':source_bounds,'housing_bounds':housing_bounds,
                  'roof_anchor_y':anchor[1],'housing_anchor_y':housing_anchor[1],'scale':list(scale)}
        bracket_height=anchor[1]-housing_anchor[1]
        add_box(housings,f'interior_pid_mount_{number}',
                (anchor[0],(anchor[1]+housing_anchor[1])/2,anchor[2]),(.10,bracket_height,.04))
        for yaw,face_index in ((0,0),(180,1)):
            direction=-1 if yaw==0 else 1
            face_z=housing_bounds[face_index][2]+direction*.001
            # Blank the old baked legends on the existing two broad faces. A
            # thin inset preserves the original textured cream perimeter while
            # providing a useful screen height without a large hanging box.
            screen_width=width-.08;screen_height=height-.02
            screen_z=housing_bounds[face_index][2]+direction*.0005
            start=len(housing['positions']);cy=housing_anchor[1]-height/2
            housing['positions'].extend((anchor[0]+x*screen_width/2,cy+y*screen_height/2,screen_z)
                                        for x,y in ((-1,-1),(1,-1),(1,1),(-1,1)))
            for triangle in ((0,2,1),(0,3,2)) if yaw==0 else ((0,1,2),(0,2,3)):
                housing['faces'].append(('black',[(start+i,(.5,.5),(0,0,direction)) for i in triangle]))
            displays.append({**metadata,'name':f'station_{number}_'+('forward' if yaw==0 else 'backward'),
                             'center':[anchor[0],cy,face_z],
                             'width':screen_width,'height':screen_height,'yaw':yaw,'role':'NEXT_STATION_VLINE'})
    # Split the original islands out of their old group exactly once; all other
    # authored geometry and texture coordinates survive without modification.
    remaining=[(material,corners) for material,corners in part['faces'] if corners[0][0] not in selected]
    parts[parts.index(part)]=compact_part(part,remaining)
    parts.extend(housings)
    return displays


def restore_destination_window_glass(parts):
    """Replace only the source's baked destination inserts with glazing.

    Some source windows have a small rectangular notch occupied by two textured
    body triangles. Keeping that old legend as well as a generated display would
    create a duplicate. Remove just those triangles and restore the complete
    planar pane through its original four outer corners. The notch's inset
    vertices/normals would otherwise leave a visible glass crease.
    """
    inserts=[];restored=[]
    for pane in list(parts):
        if pane['group']!='glass':continue
        seen=set();removed=set()
        for index in range(len(pane['positions'])):
            if index in seen:continue
            indices=component_vertices(pane,index);seen.update(indices)
            points=[pane['positions'][i] for i in indices];lo,hi=bbox(points)
            if len(indices)!=8 or not (.65<hi[1]-lo[1]<.8 and 1.2<hi[2]-lo[2]<1.5):continue
            inner=[p for p in points if lo[1]+.01<p[1]<hi[1]-.01]
            if len(inner)!=2:continue
            notch=bbox(inner+[p for p in points if abs(p[1]-hi[1])<1e-5 and
                             any(abs(p[2]-q[2])<1e-5 for q in inner)])
            inserts.append(notch)
            outer=[]
            for y,z in ((lo[1],lo[2]),(hi[1],lo[2]),(hi[1],hi[2]),(lo[1],hi[2])):
                outer.append(next(i for i in indices if abs(pane['positions'][i][1]-y)<1e-5 and abs(pane['positions'][i][2]-z)<1e-5))
            if lo[0]<0:outer.reverse()
            positions=[pane['positions'][i] for i in outer]
            normal=tuple((Vector(positions[1])-Vector(positions[0])).cross(Vector(positions[2])-Vector(positions[0])).normalized())
            uvs={i:uv for _,corners in pane['faces'] for i,uv,_ in corners if i in outer}
            restored.append({'group':'glass','positions':positions,'source':pane['source'],'restored_destination_window':True,
                             'faces':[('glass',[(i,uvs[outer[i]],normal) for i in triangle]) for triangle in ((0,1,2),(0,2,3))]})
            removed.update(indices)
        if removed:
            parts[parts.index(pane)]=compact_part(pane,[face for face in pane['faces'] if face[1][0][0] not in removed])
    for patch,(low,high) in zip(restored,inserts):
        count=0
        for part in list(parts):
            if part['group']!='body':continue
            selected=[];remaining=[]
            for face in part['faces']:
                inside=all(all(low[axis]-1e-5<=part['positions'][index][axis]<=high[axis]+1e-5
                               for axis in range(3)) for index,_,_ in face[1])
                (selected if inside else remaining).append(face)
            if selected:
                count+=len(selected)
                parts[parts.index(part)]=compact_part(part,remaining)
        if count!=2:raise ValueError(f'Expected two baked destination insert triangles, found {count}: {low}, {high}')
        # The insert's recessed box belongs to the interior mesh. Its three
        # rim faces project ahead of the new screen and must leave with the old
        # legend. Restrict the removal to this 10cm-deep, measured insert volume.
        inner_low=list(low);inner_high=list(high)
        if low[0]>0:inner_low[0]-=.10
        else:inner_high[0]+=.10
        removed=[]
        for part in list(parts):
            if part['group'] not in ('interior','interior_middle'):continue
            selected=[];remaining=[]
            for face in part['faces']:
                inside=all(all(inner_low[axis]-1e-5<=part['positions'][index][axis]<=inner_high[axis]+1e-5
                               for axis in range(3)) for index,_,_ in face[1])
                (selected if inside else remaining).append(face)
            if selected:
                removed.extend(part['positions'][index] for _,corners in selected for index,_,_ in corners)
                parts[parts.index(part)]=compact_part(part,remaining)
        if len(removed)!=24:raise ValueError(f'Expected eight old destination housing triangles, found {len(removed)//3}')
        patch['removed_housing_bounds']=bbox(removed)
    parts.extend(restored)


def boards(parts, kind, center_x):
    result=reuse_roof_pids(parts,kind)
    restore_destination_window_glass(parts)
    # One destination screen in the first fixed saloon window on each side.
    # Selecting authored glass islands avoids cab/door glazing and keeps the
    # rear cab's board beside its cab end when the carriage is reversed.
    panes=[]
    for part in parts:
        if part['group']!='glass':continue
        seen=set()
        for index in range(len(part['positions'])):
            if index in seen:continue
            indices=component_vertices(part,index);seen.update(indices)
            bounds=bbox([part['positions'][i] for i in indices]);lo,hi=bounds
            if min(abs(lo[0]),abs(hi[0]))>1.3 and hi[0]-lo[0]<.06 and hi[2]-lo[2]>1.2 and .65<hi[1]-lo[1]<.8:
                panes.append((bounds,part['source']))
    for side,yaw in ((-1,90),(1,-90)):
        candidates=[pane for pane in panes if pane[0][0][0]*side>0]
        if not candidates:raise ValueError(f'No fixed saloon window found for {kind}, side {side}')
        bounds,source=min(candidates,key=lambda pane:sum(p[2] for p in pane[0]))
        lo,hi=bounds;width=1.08;height=.22
        face_x=side*(min(abs(lo[0]),abs(hi[0]))-.01)
        center=(face_x-side*.0185,hi[1]-.01-height/2,(lo[2]+hi[2])/2)
        add_box(parts,'destination_board_backings',center,(.035,height,width))
        result.append({'name':'destination_side_'+('left' if side<0 else 'right'),
                       'center':[face_x,center[1],center[2]],'width':width-.04,'height':height-.03,
                       'yaw':yaw,'role':'DESTINATION','window_bounds':bounds,'window_source':source,
                       'housing_bounds':bbox(parts[-1]['positions'])})
    return result


def adjust_driver_seat(parts):
    """Slide the seven driver chair components forward and extend the pedestal."""
    interior = next(part for part in parts if part['source'] == 'interior')
    positions = interior['positions']
    # Bounds in physical car coordinates after scaling and the rail-head lift.
    chair = {i for i, (x, y, z) in enumerate(positions)
             if abs(x) < .32 and 1.335 < y < 2.51 and -10.45 < z < -9.90}
    # Refuse to stretch any neighbouring part if the source mesh changes.
    if len(chair) != 532 or any(len({i in chair for i, _, _ in corners}) > 1 for _, corners in interior['faces']):
        raise ValueError('VLocity driver chair topology changed')
    for i in chair:
        x, y, z = positions[i]
        positions[i] = (x, y + (.05 if y > 1.4 else 0), z - .08)


def write_obj(path, parts):
    lines=['# VLocity; metres. Raw OBJ X/Z are negated to compensate the MTR OBJ loader.',
           '# export-report.json and preview geometry use physical vehicle coordinates.', 'mtllib vlocity.mtl']
    vertex_offset=0;tex_offset=0;normal_offset=0
    for part in parts:
        lines.append('g '+part['group'])
        for p in part['positions']:
            # MTR's native OBJ path renders raw coordinates as (-X, Y, -Z),
            # whereas Blockbench interaction/display coordinates remain direct.
            lines.append('v '+' '.join(f'{v:.6f}' for v in (-p[0],p[1],-p[2])))
        uv_ids={};normal_ids={};uvs=[];normals=[]
        for _,corners in part['faces']:
            for _,uv,normal in corners:
                key=tuple(round(v,7) for v in uv)
                if key not in uv_ids:uv_ids[key]=len(uvs)+1;uvs.append(key)
                key=tuple(round(v,6) for v in normal)
                if key not in normal_ids:normal_ids[key]=len(normals)+1;normals.append(key)
        lines.extend('vt '+' '.join(f'{v:.7f}' for v in uv) for uv in uvs)
        lines.extend('vn '+' '.join(f'{v:.6f}' for v in (-n[0],n[1],-n[2])) for n in normals)
        previous=None
        for mat,corners in part['faces']:
            if mat!=previous:lines.append('usemtl '+mat);previous=mat
            face=[]
            for vi,uv,n in corners:
                ti=uv_ids[tuple(round(v,7) for v in uv)]+tex_offset
                ni=normal_ids[tuple(round(v,6) for v in n)]+normal_offset
                face.append(f'{vi+1+vertex_offset}/{ti}/{ni}')
            lines.append('f '+' '.join(face))
            # Glass must be visible from the platform and the cab/saloon.
            if mat=='glass':lines.append('f '+' '.join(reversed(face)))
        vertex_offset+=len(part['positions']);tex_offset+=len(uvs);normal_offset+=len(normals)
    path.write_text('\n'.join(lines)+'\n',encoding='utf-8')


def preview(args, cars, bogie, report, material_paths):
    if not args.previews:return
    output=Path(args.previews);output.mkdir(parents=True,exist_ok=True)
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
    materials={}
    for name,path in material_paths.items():
        m=bpy.data.materials.new('preview_'+name);m.use_nodes=True
        p=m.node_tree.nodes.get('Principled BSDF');p.inputs['Roughness'].default_value=.65
        tex=m.node_tree.nodes.new('ShaderNodeTexImage');tex.image=bpy.data.images.load(str(path),check_existing=True)
        m.node_tree.links.new(tex.outputs['Color'],p.inputs['Base Color'])
        if name=='glass':
            m.node_tree.links.new(tex.outputs['Alpha'],p.inputs['Alpha']);m.blend_method='BLEND';m.use_screen_refraction=True
        if name.endswith('_light'):
            m.node_tree.links.new(tex.outputs['Color'],p.inputs['Emission']);p.inputs['Emission Strength'].default_value=.7
        materials[name]=m
    def make(parts,label,y_offset=0,reverse=False):
        out=[]
        for i,part in enumerate(parts):
            coords=[];uvs=[];faces=[];mats=[]
            for mat,face in part['faces']:
                ids=[]
                for vi,uv,_ in face:
                    x,y,z=part['positions'][vi]
                    if reverse:x,z=-x,-z
                    ids.append(len(coords));coords.append((x,-z+y_offset,y));uvs.append(uv)
                faces.append(ids);mats.append(mat)
            mesh=bpy.data.meshes.new(label+part['group']);mesh.from_pydata(coords,[],faces);mesh.update()
            obj=bpy.data.objects.new(label+part['group'],mesh);bpy.context.collection.objects.link(obj)
            unique=list(dict.fromkeys(mats))
            for n in unique:mesh.materials.append(materials[n])
            uv_layer=mesh.uv_layers.new(name='UVMap')
            for poly,mat in zip(mesh.polygons,mats):
                poly.material_index=unique.index(mat)
                for li in poly.loop_indices:uv_layer.data[li].uv=uvs[mesh.loops[li].vertex_index]
            out.append(obj)
        return out
    objects={}
    length_c=report['cars']['cab']['length'];length_m=report['cars']['middle']['length']
    middle_offset=-(length_c+length_m)/2-.2
    rear_offset=-length_c-length_m-.4
    for label,kind,offset,rev in [('front','cab',0,False),('middle','middle',middle_offset,False),('rear','cab',rear_offset,True)]:
        objects[label]=make(cars[kind],label,offset,rev)
        for center in report['cars'][kind]['bogie_positions']:
            objects[label]+=make(bogie,label+'_bogie',offset+(center if rev else -center),rev)
    scene=bpy.context.scene;scene.render.engine='BLENDER_EEVEE';scene.eevee.use_gtao=True;scene.eevee.gtao_distance=2;scene.eevee.gtao_factor=1.1
    scene.render.resolution_x=1600;scene.render.resolution_y=1000;scene.render.resolution_percentage=100
    scene.world.color=(.35,.4,.5);scene.view_settings.view_transform='Standard';scene.view_settings.look='Medium High Contrast'
    bpy.ops.object.light_add(type='SUN',rotation=(.45,-.55,-.35));bpy.context.object.data.energy=1.6
    # Broad exterior light and small practical cabin lights make geometry readable.
    for loc,energy,size in [((8,5,15),3000,16),((-10,-20,13),2600,20),((.0,9.0,2.85),60,1.2),((0,0,3.0),180,4)]:
        bpy.ops.object.light_add(type='AREA',location=loc);o=bpy.context.object;o.data.energy=energy;o.data.size=size
        o.rotation_euler=(Vector((0,loc[1],1.5))-o.location).to_track_quat('-Z','Y').to_euler()
    bpy.ops.object.camera_add();cam=bpy.context.object;scene.camera=cam;cam.data.clip_start=.01
    def shot(name,location,target,lens=38):
        cam.location=location;cam.rotation_euler=(Vector(target)-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.lens=lens
        scene.render.filepath=str(output/(name+'.png'));bpy.ops.render.render(write_still=True)
    shot('vlocity_three_car',(46,44,24),(0,-19,1.6),46)
    second_front_offset=rear_offset-length_c
    extra=[]
    for label,kind,offset,rev in [('unit2_front','cab',second_front_offset,False),('unit2_middle','middle',second_front_offset+middle_offset,False),('unit2_rear','cab',second_front_offset+rear_offset,True)]:
        extra+=make(cars[kind],label,offset,rev)
        for center in report['cars'][kind]['bogie_positions']:extra+=make(bogie,label+'_bogie',offset+(center if rev else -center),rev)
    join_y=rear_offset-length_c/2
    shot('vlocity_six_car_coupling',(8,join_y,2.7),(0,join_y,1.3),45)
    cam.data.type='ORTHO';cam.data.ortho_scale=145
    shot('vlocity_six_car',(60,10,32),(0,-59,1.6),40)
    cam.data.type='PERSP'
    for obj in extra:obj.hide_render=True
    for label in ('middle','rear'):
        for o in objects[label]:o.hide_render=True
    shot('vlocity_front',(21,25,9),(0,0,1.8),43)
    cx=report['cars']['cab']['source_center_x']
    shot('vlocity_cab',(.2,9.0-cx,2.75),(0,10.7-cx,1.8),23)
    shot('vlocity_saloon',(0,5.7-cx,2.7),(0,-9.5-cx,2),22)
    for face in report['cars']['cab']['displays']:
        if face['role']!='NEXT_STATION_VLINE':continue
        x,y,z=face['center'];direction=1 if face['yaw']==0 else -1
        shot('vlocity_pid_'+('forward' if direction==1 else 'backward'),
             (x,-z+direction*2,y-.25),(x,-z,y),48)
    for o in objects['front']:o.hide_render=True
    for o in objects['middle']:o.hide_render=False
    shot('vlocity_middle_saloon',(0,middle_offset+7.5,2.6),(0,middle_offset-9.4,2),22)
    for o in objects['front']:o.hide_render=False
    for o in objects['middle']:o.hide_render=True
    # The scene is a review artifact, not a game resource.
    bpy.ops.wm.save_as_mainfile(filepath=str(output/'vlocity_review.blend'))


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--source',required=True);parser.add_argument('--output',required=True);parser.add_argument('--previews')
    args=parser.parse_args(sys.argv[sys.argv.index('--')+1:])
    if args.previews:args.previews=str(Path(args.previews).resolve())
    source=Path(args.source).resolve();output=Path(args.output).resolve();output.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.open_mainfile(filepath=str(source))
    texture_dir=source.parent.parent/'textures'
    material_paths={}
    for material,(filename,destination) in TEXTURES.items():
        shutil.copyfile(texture_dir/filename,output/destination);material_paths[material]=output/destination
    for material,color in SOLID_MATERIALS.items():
        png_rgba(output/(material+'.png'),color);material_paths[material]=output/(material+'.png')
    write_cab_atlas(output/'cab_panel.png');material_paths['cab_panel']=output/'cab_panel.png'
    mtl=[]
    for material,path in material_paths.items():
        # Leave shader selection to the model part's renderStage, including glass.
        mtl.extend([f'newmtl {material}','Ka 1 1 1','Kd 1 1 1','Ks 0 0 0',f'map_Kd {path.name}',''])
    (output/'vlocity.mtl').write_text('\n'.join(mtl),encoding='utf-8')
    report={'source':source.name,'source_sha256':hashlib.sha256(source.read_bytes()).hexdigest(),'blender_version':bpy.app.version_string,'meters_per_unit':1,'front_direction':'negative Z',
            'coordinate_space':'Physical vehicle coordinates, shared with Blockbench overlays and previews',
            'axis_conversion':'Physical MTR X=-Blender Y, MTR Y=Blender Z, MTR Z=-(Blender X-car center)',
            'raw_obj_conversion':'Negate physical X and Z (including normals); compensates native MTR ObjModel/render rotation',
            'rail_head_centres':[-RAIL_HEAD_CENTRE,RAIL_HEAD_CENTRE],'source_tread_center':SOURCE_TREAD_CENTRE,'bogie_lateral_scale':BOGIE_LATERAL_SCALE,'cars':{},'source_cab':'Complete closed moulded control desk rebuilt with aligned instrument fascias, knee recess, skirts and mounted controls; authored cabin, windows, seats, telephone and closed partition preserved. Live speed readout, power/brake lever and emergency button use native MTR state.'}
    # Only repetitive high-detail components are simplified; wheel profiles, cab,
    # door seals, exterior silhouette and glazing remain at their authored detail.
    for obj in bpy.data.objects:
        ratio=.55 if obj.name.startswith(('chair','chairs')) else .4 if obj.name.startswith('bogies') else None
        if ratio and obj.type=='MESH':
            mod=obj.modifiers.new('MTR repeated detail optimization','DECIMATE');mod.ratio=ratio;mod.use_collapse_triangulate=True
    deps=bpy.context.evaluated_depsgraph_get();deps.update()
    cars={}
    for kind,root_name in [('cab','exterior'),('middle','exterior_middle')]:
        root=bpy.data.objects[root_name];objects=sorted([root,*root.children_recursive],key=lambda o:o.name)
        body_points=[]
        for obj in objects:
            if obj.type=='MESH' and not obj.name.startswith(('bogies','wheel')):
                ev=obj.evaluated_get(deps);me=ev.to_mesh();body_points.extend(obj.matrix_world@v.co for v in me.vertices);ev.to_mesh_clear()
        source_bounds=bbox(body_points)
        # The nose's longest vertices are uncoupled hose tips. The Scharfenberg
        # face is behind these, at X=10.872. Register between the actual mating
        # faces so repeated three-car units connect instead of leaving a gap.
        interface_min=source_bounds[0][0]
        interface_max=10.872 if kind=='cab' else source_bounds[1][0]
        center_x=(interface_min+interface_max)/2
        transform=AXES@Matrix.Translation(Vector((-center_x,0,0)))
        parts=[];doors=[];bogie_positions=[]
        for obj in objects:
            if obj.type!='MESH':continue
            if obj.name.startswith('bogies'):
                bogie_positions.append(-(obj.matrix_world.translation.x-center_x));continue
            if obj.name.startswith('wheel'):continue
            part=evaluate_object(obj,transform,deps);parts.append(part)
            if obj.name.startswith('door_'):
                bounds=bbox(part['positions']);doors.append({'group':part['group'],'min':bounds[0],'max':bounds[1],'center':[(a+b)/2 for a,b in zip(*bounds)]})
        cab=remodel_cab(parts,component_vertices) if kind=='cab' else None
        displays=boards(parts,kind,center_x)
        if cab:displays.append(cab['display'])
        floor_y=1.07817
        # Resize around the source floor, then lift the complete train to the
        # default 3D rail head. Boarding surfaces and displays follow the body;
        # the bogies below receive the same lift without being resized.
        scale_geometry(parts,floor_y,y_offset=RAIL_Y_OFFSET)
        if cab:
            adjust_driver_seat(parts)
        for door in doors:scale_door(door,floor_y,y_offset=RAIL_Y_OFFSET)
        for display in displays:scale_display(display,floor_y,y_offset=RAIL_Y_OFFSET)
        if cab:
            # Controls use their own pivot-relative model, leaving animation to
            # native MTR cab controls instead of baking them into the body OBJ.
            scale_geometry(cab['parts'],0)
            for control in cab['controls']:
                control['pivot']=body_point(control['pivot'],floor_y,y_offset=RAIL_Y_OFFSET)
            write_obj(output/'cab_controls.obj',cab['parts'])
        parts=merge_parts(parts);cars[kind]=parts;write_obj(output/(kind+'.obj'),parts)
        bounds=bbox([p for part in parts for p in part['positions']])
        report['cars'][kind]={'source_root':root_name,'source_center_x':center_x,'source_envelope':source_bounds,'source_coupling_planes':[interface_min,interface_max],
                            'length':interface_max-interface_min,'width':(source_bounds[1][1]-source_bounds[0][1])*BODY_SCALE,
                            'body_scale':{'x':BODY_SCALE,'y':BODY_SCALE,'z':1,'anchor_y':floor_y},
                            'vertical_offset':RAIL_Y_OFFSET,'floor_y':floor_y+RAIL_Y_OFFSET,'bounds':bounds,'bogie_positions':sorted(bogie_positions),'doors':doors,'displays':displays,
                            'coupling_padding1':0 if kind=='cab' else .1,'coupling_padding2':.1,
                            'triangles':sum(len(part['faces'])+sum(mat=='glass' for mat,_ in part['faces']) for part in parts),
                            'groups':[{'name':p['group'],'stage':stage_for(p['group']),'source':p['source'],'triangles':len(p['faces'])+sum(mat=='glass' for mat,_ in p['faces'])} for p in parts]}
        if cab:
            report['cars'][kind]['cab_controls']=cab['controls']
            report['cars'][kind]['cab_remodel']={key:cab[key] for key in ('source_control_seeds','source_vertices_removed','source_control_triangles_removed','source_desk_face_indices_removed')}
            report['cars'][kind]['cab_desk']=cab['desk']
            report['cars'][kind]['cab_control_triangles']=sum(len(part['faces']) for part in cab['parts'])
            if args.previews:
                for part,control in zip(cab['parts'],cab['controls']):
                    cars[kind].append({**part,'positions':[tuple(p[i]+control['pivot'][i] for i in range(3)) for p in part['positions']]})
    bogie_root=bpy.data.objects['bogies'];bogie_center=bogie_root.matrix_world.translation.x
    transform=AXES@Matrix.Translation(Vector((-bogie_center,0,0)))
    bogie=[]
    for obj in sorted([bogie_root,*bogie_root.children_recursive],key=lambda o:o.name):
        part=evaluate_object(obj,transform,deps,BOGIE_LATERAL_SCALE,obj.name.startswith('wheel'));part['group']='bogie';bogie.append(part)
    translate_geometry(bogie,RAIL_Y_OFFSET)
    bogie=merge_parts(bogie);write_obj(output/'bogie.obj',bogie)
    report['bogie']={'triangles':sum(len(p['faces']) for p in bogie),'bounds':bbox([v for p in bogie for v in p['positions']]),
                     'tread_center':RAIL_HEAD_CENTRE,'source_tread_y':SOURCE_TREAD_Y,'tread_y':RAIL_HEAD_Y,'vertical_offset':RAIL_Y_OFFSET}
    report['three_car_triangles']=2*(report['cars']['cab']['triangles']+report['cars']['cab'].get('cab_control_triangles',0))+report['cars']['middle']['triangles']+6*report['bogie']['triangles']
    (output/'export-report.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    print('VLOCITY_EXPORT '+json.dumps({'cars':{k:{n:v[n] for n in ['length','width','bogie_positions','triangles']} for k,v in report['cars'].items()},'three_car_triangles':report['three_car_triangles']}))
    preview(args,cars,bogie,report,material_paths)


if __name__=='__main__':main()
