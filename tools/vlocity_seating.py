"""Capacity-correct interior adaptation of the supplied JoTrain donor.

Run inside Blender after loading the donor scene.  All returned objects use
world-space source coordinates: +X points towards the driving cab, Y is across
the car and Z is up.  Originals are never edited.  This is a reconstruction
with explicit clearances, not a verified VL119 production seating plan.
"""
from dataclasses import dataclass
import bpy
from mathutils import Matrix, Vector


@dataclass
class SeatingResult:
    replacements: dict
    extras: list
    fixed_seats: int
    tip_up_seats: int
    notes: list


_cache = {}


def components(obj):
    """Connected components, with immutable world bounds and vertex membership."""
    key = obj.data.as_pointer()
    if key in _cache:
        return _cache[key]
    adj = [[] for _ in obj.data.vertices]
    for edge in obj.data.edges:
        a, b = edge.vertices
        adj[a].append(b)
        adj[b].append(a)
    unseen = set(range(len(adj)))
    result = []
    while unseen:
        first = min(unseen)
        unseen.remove(first)
        pending, ids = [first], []
        while pending:
            i = pending.pop()
            ids.append(i)
            for j in adj[i]:
                if j in unseen:
                    unseen.remove(j)
                    pending.append(j)
        pts = [obj.matrix_world @ obj.data.vertices[i].co for i in ids]
        lo = tuple(min(p[k] for p in pts) for k in range(3))
        hi = tuple(max(p[k] for p in pts) for k in range(3))
        result.append(dict(ids=set(ids), n=len(ids), lo=lo, hi=hi,
                           center=tuple((a+b)/2 for a,b in zip(lo,hi)),
                           size=tuple(b-a for a,b in zip(lo,hi))))
    _cache[key] = result
    return result


def selected(obj, predicate):
    return set().union(*(c['ids'] for c in components(obj) if predicate(c)))


def all_ids(obj):
    return set(range(len(obj.data.vertices)))


def mesh_parts(name, parts):
    """Combine selected source islands while preserving diffuse UVs/materials.

    parts contains (source_object, selected_vertex_ids, world_transform).
    Reflective transforms reverse winding as well as positions.
    """
    verts, faces, uv_faces, normal_faces, mat_ids, smooth, materials = [], [], [], [], [], [], []
    for obj, keep, transform in parts:
        source = obj.data
        transform = transform or Matrix.Identity(4)
        world = transform @ obj.matrix_world
        reflected = world.to_3x3().determinant() < 0
        normal_matrix = world.to_3x3().inverted().transposed()
        vmap = {}
        for i in sorted(keep):
            vmap[i] = len(verts)
            verts.append(tuple(world @ source.vertices[i].co))
        mat_map = {}
        for i, mat in enumerate(source.materials):
            if mat not in materials:
                materials.append(mat)
            mat_map[i] = materials.index(mat)
        uv = source.uv_layers.active
        for poly in source.polygons:
            if not all(i in keep for i in poly.vertices):
                continue
            vertex_order = list(poly.vertices)
            texture_coords = [tuple(uv.data[i].uv) if uv else (.5,.5)
                              for i in poly.loop_indices]
            normals = [tuple((normal_matrix @ source.corner_normals[i].vector).normalized())
                       for i in poly.loop_indices]
            if reflected:
                vertex_order.reverse()
                texture_coords.reverse()
                normals.reverse()
            faces.append(tuple(vmap[i] for i in vertex_order))
            uv_faces.append(texture_coords)
            normal_faces.append(normals)
            mat_ids.append(mat_map.get(poly.material_index,0))
            smooth.append(poly.use_smooth)
    mesh = bpy.data.meshes.new(name+'_mesh')
    mesh.from_pydata(verts, [], faces)
    for mat in materials:
        mesh.materials.append(mat)
    layer = mesh.uv_layers.new(name='UVMap')
    for poly, coords, material, shading in zip(mesh.polygons,uv_faces,mat_ids,smooth):
        poly.material_index = material
        poly.use_smooth = shading
        for i, coord in zip(poly.loop_indices, coords):
            layer.data[i].uv = coord
    mesh.update()
    mesh.normals_split_custom_set([n for face in normal_faces for n in face])
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    obj['vlocity_seating_temporary'] = True
    return obj


def fixed_count(obj):
    # Each donor seat has one connected 90-vertex cushion/back assembly.
    return sum(c['n'] == 90 and .7 < c['size'][2] < .95 for c in components(obj))


def fixed_pair(obj, row_x, side):
    # Complete pair: two upholstered seats, shared armrests, legs and grab loop.
    return selected(obj, lambda c: c['center'][1]*side > 0 and
                    abs(c['center'][0]-row_x) < .35)


def tip_groups(obj):
    result=[]
    cc=components(obj)
    for seat in cc:
        if not (seat['n']==12 and .45<seat['size'][2]<.55
                and abs(seat['center'][1])>1.15 and seat['hi'][2]<1.9):
            continue
        x,y,_=seat['center']
        ids=set().union(*(c['ids'] for c in cc if c['n'] in (12,15,24)
                         and abs(c['center'][0]-x)<.23
                         and c['center'][1]*y>0 and abs(c['center'][1])>1.15
                         and c['hi'][2]<1.9))
        result.append(dict(x=x,y=y,ids=ids))
    return sorted(result,key=lambda g:(g['y'],g['x']))


def plain_uv(obj, dark=False):
    """Sample a donor flat surface, preserving the existing interior atlas."""
    uv=obj.data.uv_layers.active
    candidates=[]
    for poly in obj.data.polygons:
        p=obj.matrix_world @ poly.center
        n=obj.matrix_world.to_3x3() @ poly.normal
        if dark:
            suitable=9.6<p.x<10.3 and 1.5<p.z<2.0
        else:
            suitable=abs(p.y)>1.2 and 2.0<p.z<3.1 and abs(n.y)>.8
        if suitable and poly.area>.005:
            candidates.append(poly)
    if not candidates:
        raise ValueError('No donor interior atlas surface suitable for WC finish')
    poly=max(candidates,key=lambda p:p.area)
    value=sum((uv.data[i].uv for i in poly.loop_indices),Vector((0,0)))/len(poly.loop_indices)
    return tuple(value)


def facilities(car, interior):
    """Closed, thick-walled WC enclosures and a visible door on the aisle side."""
    cream=plain_uv(interior)
    dark=plain_uv(interior,True)
    verts,faces,uvs=[],[],[]
    def box(lo,hi,uv):
        x,y,z=lo;X,Y,Z=hi
        start=len(verts)
        verts.extend([(x,y,z),(X,y,z),(X,Y,z),(x,Y,z),
                      (x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)])
        for f in [(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)]:
            faces.append(tuple(start+i for i in f));uvs.append(uv)
    x0,x1=-10.495,(-7.80 if car=='dmd' else -8.949)
    y0,y1=-1.293,(.05 if car=='dmd' else -.293)
    z0,z1=1.07817,3.12
    t=.035
    box((x0,y0,z0),(x1,y0+t,z1),cream)
    box((x0,y1-t,z0),(x1,y1,z1),cream)
    box((x0,y0,z0),(x0+t,y1,z1),cream)
    box((x1-t,y0,z0),(x1,y1,z1),cream)
    box((x0,y0,z1-t),(x1,y1,z1),cream)
    # Door outline, recessed-looking leaf, and pull handle: closed static scenery.
    dx0=x0+.30;dx1=min(dx0+.88,x1-.10)
    box((dx0-.025,y1+.002,z0+.01),(dx1+.025,y1+.018,3.04),dark)
    box((dx0,y1+.020,z0+.025),(dx1,y1+.029,3.015),cream)
    box((dx1-.12,y1+.03,1.91),(dx1-.07,y1+.065,2.07),dark)
    mesh=bpy.data.meshes.new('vlocity_'+car+'_wc_mesh');mesh.from_pydata(verts,[],faces)
    mesh.materials.append(bpy.data.materials['interior'])
    layer=mesh.uv_layers.new(name='UVMap')
    for poly,uv in zip(mesh.polygons,uvs):
        for i in poly.loop_indices:layer.data[i].uv=uv
    mesh.update()
    obj=bpy.data.objects.new('vlocity_'+car+'_wc',mesh);bpy.context.scene.collection.objects.link(obj)
    obj['vlocity_seating_temporary']=True
    obj['reconstructed_facility']='accessible toilet' if car=='dmd' else 'standard toilet'
    return obj


def prepare_seating(car):
    car=car.lower()
    if car not in ('dmd','dm','tm'):
        raise ValueError('car must be dmd, dm or tm')
    tipsource=bpy.data.objects['interior_middle']
    groups=tip_groups(tipsource)
    if len(groups)!=12:
        raise ValueError('Expected 12 donor folding seats; source topology changed')
    notes=['Reconstructed layout matched to published modern capacities; not a verified VL119 production plan.']
    replacements={};extras=[]
    mirror=Matrix.Diagonal((1,-1,1,1))
    if car=='tm':
        source=bpy.data.objects['chairs']
        if fixed_count(source)!=72:raise ValueError('Expected 72 donor TM fixed seats')
        negative=selected(source,lambda c:c['center'][1]<0)
        chairs=mesh_parts('vlocity_tm_chairs',[(source,negative,None),(source,negative,mirror)])
        replacements['chairs']=chairs
        interior=bpy.data.objects['interior.001']
        remove=selected(interior,lambda c:c['lo'][0]>-23.76 and c['hi'][0]<-22.50
                        and c['center'][1]>.2 and c['size'][0]<2)
        replacements['interior.001']=mesh_parts('vlocity_tm_interior',[(interior,all_ids(interior)-remove,None)])
        keep_groups=[]
        for side in (-1,1):
            bank=sorted([g for g in groups if g['y']*side>0],key=lambda g:g['x'])
            keep_groups.extend(bank[::2])
        all_tips=set().union(*(g['ids'] for g in groups))
        keep_tips=set().union(*(g['ids'] for g in keep_groups))
        replacements['interior_middle']=mesh_parts('vlocity_tm_accessible',[(tipsource,all_ids(tipsource)-all_tips|keep_tips,None)])
        fixed,tip_count=76,6
        notes.append('Original 38-seat negative-Y bank mirrored across the aisle; central positive-Y luggage module removed. Six of twelve donor folded seats retained, three per side; wheelchair support posts retained.')
    else:
        source=bpy.data.objects['chair'];interior=bpy.data.objects['interior']
        if fixed_count(source)!=66:raise ValueError('Expected 66 donor driving-car fixed seats')
        remove_interior=selected(interior,lambda c:
            c['lo'][0]>-10.65 and c['hi'][0]<-8.70 and c['size'][0]<2 and
            (c['center'][1]<-.15 or c['center'][1]>.30))
        if car=='dm':
            positive=selected(source,lambda c:c['center'][1]>0)
            chair_parts=[(source,positive,None),(source,positive,mirror)]
            remove_interior |= selected(interior,lambda c:
                c['lo'][0]>-2.30 and c['hi'][0]<-1.0 and c['center'][1]<-.2 and c['size'][0]<2)
            fixed=72
            notes.append('Original 36-seat positive-Y bank mirrored across aisle; central negative-Y luggage module removed. Standard WC replaces the rear water/ladder cabinet; two folded seats occupy the opposite bay.')
        else:
            remove_chairs=set()
            for x,side in [(-8.1004,-1),(-8.5269,1),(-7.7619,1)]:
                remove_chairs |= fixed_pair(source,x,side)
            chair_parts=[(source,all_ids(source)-remove_chairs,None)]
            for side in (-1,1):
                template=fixed_pair(source,5.7101,side)
                chair_parts.append((source,template,Matrix.Translation((6.49-5.7101,0,0))))
            # Remove the rear divider/shelves in each forward luggage bay;
            # retain its outer divider by the vestibule at X about 6.93.
            remove_interior |= selected(interior,lambda c:
                c['lo'][0]>6.0 and c['hi'][0]<7.0 and c['lo'][0]<6.88
                and abs(c['center'][1])>.2 and c['size'][0]<1.1)
            fixed=64
            notes.append('Six rear fixed seats removed for the accessible WC and clear opposite bypass; four detailed seats added at X=6.49 in the forward luggage bays. Added seats end at X<6.81, before doors begin at X=7.05. Two folded seats face the clear rear bay.')
        chairs=mesh_parts('vlocity_'+car+'_chairs',chair_parts)
        replacements['chair']=chairs
        replacements['interior']=mesh_parts('vlocity_'+car+'_interior',[(interior,all_ids(interior)-remove_interior,None)])
        prototype=sorted([g for g in groups if g['y']>0],key=lambda g:g['x'])[0]
        tip_parts=[]
        for x in (-10.04,-9.23):
            tip_parts.append((tipsource,prototype['ids'],Matrix.Translation((x-prototype['x'],0,0))))
        extras.append(mesh_parts('vlocity_'+car+'_folding_seats',tip_parts))
        extras.append(facilities(car,interior))
        tip_count=2
    actual=fixed_count(chairs)
    if actual!=fixed:
        raise AssertionError(f'{car}: expected {fixed} fixed seats, found {actual}')
    return SeatingResult(replacements,extras,fixed,tip_count,notes)
