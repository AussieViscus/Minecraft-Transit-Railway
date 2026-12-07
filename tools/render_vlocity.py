"""Offline Blender review of delivered VLocity OBJ/MTL/PNG assets.

blender --background --disable-autoexec --python tools/render_vlocity.py -- \
    artifacts/vlocity-preview [--quick] [--first-only]
These are geometry/UV inspection renders, never Minecraft gameplay captures.
"""
import argparse, json, math, sys
from pathlib import Path
import bpy
from mathutils import Vector, Matrix

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'resourcepacksforgpt/MTR_Victorian_Trains_4.0_250318/assets/mtr/vline_vlocity'
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('output',nargs='?',type=Path,default=ROOT/'artifacts/vlocity-preview')
parser.add_argument('--views',nargs='+',help='Render only the named output stems')
for flag in ('quick','first-only','nose-only'):parser.add_argument('--'+flag,action='store_true')
args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
DEST=args.output if args.output.is_absolute() else ROOT/args.output
DEST.mkdir(parents=True,exist_ok=True)
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)

def read_json(path):return json.loads(path.read_text(encoding='utf-8'))
def obj_vector(point,reverse=False):
    # OBJ -> author (-X,Y,-Z) -> Blender (author X,-author Z,author Y).
    x,y,z=point;v=Vector((-x,z,y))
    if reverse:v.x,v.y=-v.x,-v.y
    return v
def author_vector(point,reverse=False):
    x,y,z=point;return Vector((-x if reverse else x,z if reverse else -z,y))

def load_materials():
    textures={};name=''
    for mtl in ASSETS.glob('*.mtl'):
        for line in mtl.read_text().splitlines():
            p=line.split()
            if not p:continue
            if p[0]=='newmtl':name=p[1]
            elif p[0]=='map_Kd':textures[name]=mtl.parent/p[1]
    result={}
    for name,path in textures.items():
        mat=bpy.data.materials.new(name);mat.use_nodes=True
        nt=mat.node_tree;bs=nt.nodes.get('Principled BSDF');bs.inputs['Roughness'].default_value=.67
        tex=nt.nodes.new('ShaderNodeTexImage');tex.image=bpy.data.images.load(str(path),check_existing=True)
        tex.interpolation='Linear' if name.startswith('donor_') else 'Closest'
        nt.links.new(tex.outputs['Color'],bs.inputs['Base Color']);nt.links.new(tex.outputs['Alpha'],bs.inputs['Alpha'])
        mat.surface_render_method='DITHERED';mat.use_backface_culling=True
        if name.startswith('lamp_'):
            nt.links.new(tex.outputs['Color'],bs.inputs['Emission Color']);bs.inputs['Emission Strength'].default_value=1.5
        result[name]=mat
    return result
MATERIALS=load_materials();DOOR_OBJECTS=[]

def load_obj(name,offset=0,reverse=False,car='dmd',bogie_offset=0):
    vertices=[];uvs=[];normals=[];sections={};group='';material=''
    for line in (ASSETS/(name+'.obj')).read_text().splitlines():
        p=line.split()
        if not p:continue
        if p[0]=='v':
            v=obj_vector(tuple(map(float,p[1:4])),reverse);v.y-=offset+bogie_offset;vertices.append(v)
        elif p[0]=='vt':uvs.append(tuple(map(float,p[1:3])))
        elif p[0]=='vn':normals.append(obj_vector(tuple(map(float,p[1:4])),reverse).normalized())
        elif p[0]=='g':group=p[1]
        elif p[0]=='usemtl':material=p[1]
        elif p[0]=='f' and not group.startswith('reverse_'):
            sections.setdefault((group,material),[]).append([tuple(int(i)-1 for i in t.split('/')) for t in p[1:]])
    result=[]
    for (group,material),raw_faces in sections.items():
        # Cycles lacks MTR shadow backface culling; remove exact coincident
        # opposite triangles without touching indexed donor geometry otherwise.
        seen=set();faces=[]
        for face in raw_faces:
            key=tuple(sorted(tuple(vertices[p[0]]) for p in face))
            if key not in seen:seen.add(key);faces.append(face)
        used=sorted({r[0] for face in faces for r in face});remap={old:new for new,old in enumerate(used)}
        mesh=bpy.data.meshes.new(name+'_'+group)
        undo_pbc=name=='cab_controls' and group=='power_brake_lever'
        points=[Vector((-vertices[i].x,-vertices[i].y-2*offset,vertices[i].z)) if undo_pbc else vertices[i] for i in used]
        mesh.from_pydata(points,[],[[remap[r[0]] for r in face] for face in faces]);mesh.update()
        uv_layer=mesh.uv_layers.new();loop_normals=[None]*len(mesh.loops)
        for polygon,face in zip(mesh.polygons,faces):
            polygon.use_smooth=True
            for li,r in zip(polygon.loop_indices,face):
                uv_layer.data[li].uv=uvs[r[1]];n=normals[r[2]]
                loop_normals[li]=Vector((-n.x,-n.y,n.z)) if undo_pbc else n
        mesh.normals_split_custom_set(loop_normals)
        ob=bpy.data.objects.new(name+'_'+group,mesh);bpy.context.collection.objects.link(ob);mesh.materials.append(MATERIALS[material])
        ob['car']=car;ob['group']=group;ob['reverse']=reverse
        if group.startswith('door_'):DOOR_OBJECTS.append(ob)
        result.append(ob)
    return result

RUNTIME=read_json(ASSETS/'runtime_parameters.json') if (ASSETS/'runtime_parameters.json').exists() else {}
REGISTRY=read_json(ASSETS.parent/'mtr_custom_resources.json')['vehicles']
def vehicle(car):
    suffix=f'/exterior_{car}.obj'
    return next(v for v in REGISTRY if any(m.get('modelResource','').endswith(suffix) for m in v.get('models',[])))

def build_car(kind,offset,reverse=False):
    registration=vehicle(kind)
    for name in ('exterior_'+kind,'saloon_'+kind):load_obj(name,offset,reverse,kind)
    for position in RUNTIME.get('bogie_positions',{}).get(kind,[registration['bogie1Position'],registration['bogie2Position']]):load_obj('bogie',offset,reverse,kind,position)
    if (ASSETS/f'display_housings_{kind}.obj').exists():load_obj('display_housings_'+kind,offset,reverse,kind)
    if kind!='tm':
        if (ASSETS/'cab_overlay.obj').exists():load_obj('cab_overlay',offset,reverse,kind)
        if RUNTIME.get('cab',{}).get('pivots'):
            for ob in load_obj('cab_controls',offset,reverse,kind):
                ob.location+=author_vector(RUNTIME['cab']['pivots'][ob['group']],reverse)

lengths={k:vehicle(k)['length'] for k in ('dmd','tm','dm')}
offsets={'dmd':0,'tm':(lengths['dmd']+lengths['tm'])/2};offsets['dm']=offsets['tm']+(lengths['tm']+lengths['dm'])/2
for kind in ('dmd','tm','dm'):build_car(kind,offsets[kind],kind=='dm')

def basic(name,color,emission=False):
    mat=bpy.data.materials.new(name);mat.use_nodes=True;bs=mat.node_tree.nodes.get('Principled BSDF')
    bs.inputs['Base Color'].default_value=(*color,1);bs.inputs['Roughness'].default_value=.8
    if emission:bs.inputs['Emission Color'].default_value=(*color,1);bs.inputs['Emission Strength'].default_value=1
    return mat

def preview_text(text,centre,right,up,width,height,material,offset=0,reverse=False):
    """Inspection-only glyphs; no rendered text is written to pack assets."""
    r=author_vector(right,reverse).normalized();u=author_vector(up,reverse).normalized();n=r.cross(u).normalized()
    bpy.ops.object.text_add();ob=bpy.context.object;ob.name='PREVIEW ONLY '+text
    ob.data.body=text;ob.data.align_x='CENTER';ob.data.align_y='CENTER';ob.data.size=height;ob.data.extrude=0
    ob.data.materials.append(material)
    ob.location=author_vector(centre,reverse)+n*.002+Vector((0,-offset,0))
    ob.rotation_euler=Matrix((r,u,n)).transposed().to_euler()
    bpy.context.view_layer.update()
    scale=min(1,width/max(ob.dimensions.x,ob.dimensions.y,.0001))
    ob.scale=(scale,scale,scale)
    ob.visible_shadow=False

amber=basic('Preview sample amber text',(1,.34,.035),True)
speed_white=basic('Preview sample speed digits',(.95,.98,.84),True)
for kind in ('dmd','tm','dm'):
    reverse=kind=='dm';off=offsets[kind]
    for p in RUNTIME.get('side_pid_centres',{}).get(kind,[]):
        side=-1 if p[0]<0 else 1
        preview_text('Southern Cross',p,(0,0,-side),(0,1,0),.94,.105,amber,off,reverse)
    if kind in RUNTIME.get('saloon_pids',{}):
        x,y,z=RUNTIME['saloon_pids'][kind]
        for sign in (-1,1):preview_text('Next: Southern Cross',(x,y,z+sign*.027),(sign,0,0),(0,1,0),.73,.075,amber,off,reverse)
    if kind!='tm' and RUNTIME.get('cab',{}).get('speedometer'):
        speed=RUNTIME['cab']['speedometer'];pitch=math.radians(speed['rotation'][0])
        preview_text('0',speed['centre'],(1,0,0),(0,math.cos(pitch),-math.sin(pitch)),speed['width'],speed['height']*.85,speed_white,off,reverse)

def set_doors(opened):
    for ob in DOOR_OBJECTS:
        motion=RUNTIME['door_animation'][ob['car']];group=ob['group']
        side=-1 if '_xn_' in group else 1;index=int(group.rsplit('_',1)[1])
        p=(side*(motion['plug_x'] if opened else motion['closed_plug_x']),0,
           (motion['first_door_z_sign'] if index==1 else motion['second_door_z_sign'])*motion['travel_z'] if opened else 0)
        ob.location=author_vector(p,ob['reverse'])
if RUNTIME.get('door_animation'):set_doors(False)
def cube(name,location,size,material):
    bpy.ops.mesh.primitive_cube_add(size=1,location=location);ob=bpy.context.object;ob.name=name;ob.scale=size;ob.data.materials.append(material);return ob
ground=basic('Preview ballast',(.19,.22,.25));rail=basic('Default rail',(.45,.47,.49));tie=basic('Sleeper',(.32,.31,.28))
cube('Preview ground',(0,-25,-.18),(220,220,.15),ground)
for x in (-.7516915,.7516915):cube('Standard rail',(x,-25,-.035),(.068383,110,.09),rail)
for y in range(-80,30):cube('Sleeper',(0,y,-.1),(2.5,.24,.10),tie)
world=bpy.context.scene.world;world.use_nodes=True
world.node_tree.nodes['Background'].inputs[0].default_value=(.55,.65,.8,1);world.node_tree.nodes['Background'].inputs[1].default_value=.5
bpy.ops.object.light_add(type='SUN',location=(20,10,50));bpy.context.object.rotation_euler=(.5,-.35,-.4);bpy.context.object.data.energy=2.2
for y in (5,-15,-40):
    bpy.ops.object.light_add(type='AREA',location=(-6,y,12));l=bpy.context.object.data;l.energy=2000;l.shape='DISK';l.size=12
scene=bpy.context.scene;scene.render.engine='CYCLES';scene.cycles.samples=8 if args.quick else 24;scene.cycles.use_denoising=True
scene.render.resolution_x=1600;scene.render.resolution_y=1000;scene.render.resolution_percentage=50 if args.quick else 100
scene.view_settings.view_transform='AgX'
bpy.ops.object.camera_add();camera=bpy.context.object;scene.camera=camera
# An in-render label explicitly distinguishes this from gameplay validation.
bpy.ops.object.text_add();label=bpy.context.object;label.parent=camera;label.data.size=.012;label.data.extrude=0
label.data.materials.append(basic('Review label',(.015,.025,.045),True));label.visible_shadow=False;label.visible_diffuse=False;label.visible_glossy=False

def render(name,position,target,lens,title):
    if args.views and name not in args.views:return
    camera.location=position;camera.rotation_euler=(Vector(target)-camera.location).to_track_quat('-Z','Y').to_euler();camera.data.type='PERSP';camera.data.lens=lens
    if name=='02-three-car-set':
        camera.data.type='ORTHO';camera.data.ortho_scale=84
    label.data.body='OFFLINE MODEL REVIEW  |  '+title
    hw=camera.data.ortho_scale/2 if camera.data.type=='ORTHO' else math.tan(camera.data.angle_x/2)
    hh=hw*scene.render.resolution_y/scene.render.resolution_x
    label.data.size=.032*hw
    label.location=(-hw+.035*hw,hh-.06*hw,-1);label.rotation_euler=(0,0,0)
    scene.render.filepath=str(DEST/(name+'.png'));bpy.ops.render.render(write_still=True)

if args.nose_only:
    render('05-cab-quarter',(-7.2,18.5,4.6),(0,10.7,2.15),51,'Front cab')
    render('06-cab-front',(0,22,3.4),(0,11.5,2.25),61,'Front elevation')
    render('07-cab-profile',(-12,10.6,3.5),(0,10.6,2.3),61,'Cab profile')
    sys.exit(0)
render('01-front-quarter',(-20,28,9),(0,1,1.7),48,'DMD + TM + DM | sample display text')
if args.first_only:sys.exit(0)
render('02-three-car-set',(-52,10,34),(0,-24,1.3),33,'Three separate carriages')
for y in (-3,3,8,10):
    bpy.ops.object.light_add(type='AREA',location=(0,y,3.25));bpy.context.object.data.energy=35;bpy.context.object.data.size=2
render('03-passenger-saloon',(0,-7.0,2.60),(0,6,2.20),23,'Passenger saloon | review fill lighting')
render('04-driver-cab',(.42,10.80,2.53),(-.10,11.72,2.06),24,'Driver cab | sample speed 0 km/h')
if RUNTIME.get('door_animation'):
    set_doors(True)
    render('05-doors-open',(-20,28,9),(0,1,1.7),48,'Doors fully open | actual animation offsets')
    render('06-entrance-open',(-7.2,10.2,3.2),(0,-RUNTIME['doors']['dmd'][0],2.2),43,'Front vestibule | door clearance review')
print('Offline review images:',DEST)
