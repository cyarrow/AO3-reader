"""Renders app/src/main/res/drawable-nodpi/cover_cloth.webp, the grayscale cloth cover the app dyes per work.

Run from the repository root with:  pip install bpy pillow && python design/blender/cover_cloth.py
"""
import os, tempfile
import bpy, math
bpy.ops.wm.read_factory_settings(use_empty=True)
s=bpy.context.scene; s.render.engine='CYCLES'; s.cycles.samples=96; s.cycles.use_denoising=False
s.render.film_transparent=True; s.render.resolution_x=600; s.render.resolution_y=880
s.view_settings.view_transform='Standard'
def box(n,x0,x1,y0,y1,z0,z1,bev,mat):
    bpy.ops.mesh.primitive_cube_add(size=1,location=((x0+x1)/2,(y0+y1)/2,(z0+z1)/2)); o=bpy.context.object
    o.scale=(x1-x0,y1-y0,z1-z0); bpy.ops.object.transform_apply(scale=True)
    b=o.modifiers.new('b','BEVEL'); b.width=bev; b.segments=6; o.data.materials.append(mat); 
    for p in o.data.polygons: p.use_smooth=True
    o.modifiers.new('w','WEIGHTED_NORMAL'); return o
m=bpy.data.materials.new('cloth'); m.use_nodes=True; nt=m.node_tree; N=nt.nodes; L=nt.links
bs=N['Principled BSDF']; bs.inputs['Roughness'].default_value=.85; bs.inputs['Base Color'].default_value=(.8,.8,.8,1)
tc=N.new('ShaderNodeTexCoord')
def wave(d):
    w=N.new('ShaderNodeTexWave'); w.bands_direction=d; w.inputs['Scale'].default_value=26; w.inputs['Distortion'].default_value=1.2; w.inputs['Detail Scale'].default_value=3
    L.new(tc.outputs['Object'],w.inputs['Vector']); return w
a,b=wave('X'),wave('Y')
mx=N.new('ShaderNodeMath'); mx.operation='MAXIMUM'; L.new(a.outputs['Fac'],mx.inputs[0]); L.new(b.outputs['Fac'],mx.inputs[1])
bu=N.new('ShaderNodeBump'); bu.inputs['Strength'].default_value=.55; bu.inputs['Distance'].default_value=.012
L.new(mx.outputs[0],bu.inputs['Height']); L.new(bu.outputs['Normal'],bs.inputs['Normal'])
box('spine',-1.5,-1.34,-2.2,2.2,0,.2,.07,m); box('hinge',-1.4,-1.2,-2.2,2.2,0,.11,.02,m); box('board',-1.25,1.5,-2.2,2.2,0,.2,.05,m)
bpy.ops.object.light_add(type='AREA',location=(-5,5,5)); l=bpy.context.object; l.data.energy=620; l.data.size=2.5
l.rotation_euler=(-l.location).to_track_quat('-Z','Y').to_euler()
w=bpy.data.worlds.new('w'); s.world=w; w.use_nodes=True; w.node_tree.nodes['Background'].inputs[0].default_value=(1,1,1,1); w.node_tree.nodes['Background'].inputs[1].default_value=.45
bpy.ops.object.camera_add(location=(0,0,10)); c=bpy.context.object; c.data.type='ORTHO'; c.data.ortho_scale=4.4; s.camera=c
raw=os.path.join(tempfile.mkdtemp(),'cover.png'); s.render.filepath=raw; bpy.ops.render.render(write_still=True)

# Normalize so flat cloth sits at 86% white: multiplying by a dye color then gives nearly that color.
from PIL import Image
l,a=Image.open(raw).convert('LA').resize((480,704),Image.LANCZOS).split()
flat=sorted(p for p,q in zip(l.tobytes(),a.tobytes()) if q>250); k=.86*255/flat[len(flat)//2]
l=l.point(lambda p:min(255,int(p*k)))
Image.merge('LA',(l,a)).convert('RGBA').save('app/src/main/res/drawable-nodpi/cover_cloth.webp',quality=70)
