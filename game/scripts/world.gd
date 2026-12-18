extends Node3D

const PLAYER = preload("res://scripts/player.gd")
var mats := {}

func _ready():
    _materials()
    _build_world()
    _build_player()
    _build_hud()
    _build_lighting()

func mat(n, c, rough=0.85, metal=0.0):
    var m=StandardMaterial3D.new()
    m.albedo_color=c
    m.roughness=rough
    m.metallic=metal
    mats[n]=m
    return m

func _materials():
    mat("asphalt",Color("#292d31"))
    mat("concrete",Color("#8c8980"))
    mat("grass",Color("#526b43"))
    mat("brick",Color("#a45d43"))
    mat("stucco",Color("#c5ad86"))
    mat("blue",Color("#667c88"))
    mat("roof",Color("#403d3a"))
    mat("glass",Color("#263b48"),0.22,0.25)
    mat("white",Color("#e4dfd1"))
    mat("black",Color("#17191c"))
    mat("red",Color("#9c3028"),0.32)
    mat("green",Color("#49634a"))
    mat("yellow",Color("#d0a94f"))
    mat("skin",Color("#a96e4c"))
    mat("shirt",Color("#e0d9c8"))
    mat("pants",Color("#343e4a"))
    mat("rubber",Color("#111315"))
    mat("leaf",Color("#34583a"))
    mat("wood",Color("#654b35"))

func box(parent, pos, size, material, collision=false):
    var mesh=BoxMesh.new()
    mesh.size=size
    var mi=MeshInstance3D.new()
    mi.mesh=mesh
    mi.position=pos
    mi.material_override=mats[material] if typeof(material)==TYPE_STRING else material
    parent.add_child(mi)
    if collision:
        var body=StaticBody3D.new()
        body.position=pos
        var shape=CollisionShape3D.new()
        var s=BoxShape3D.new()
        s.size=size
        shape.shape=s
        body.add_child(shape)
        parent.add_child(body)
    return mi

func cylinder(parent,pos,r,h,material):
    var mesh=CylinderMesh.new()
    mesh.top_radius=r
    mesh.bottom_radius=r
    mesh.height=h
    var mi=MeshInstance3D.new()
    mi.mesh=mesh
    mi.position=pos
    mi.material_override=mats[material]
    parent.add_child(mi)
    return mi

func _build_world():
    box(self,Vector3(0,-0.28,0),Vector3(100,0.5,100),"grass",true)
    _add_bounds()
    box(self,Vector3(0,-0.08,0),Vector3(15,0.18,100),"asphalt")
    box(self,Vector3(0,0.015,0),Vector3(15,0.035,100),"asphalt")
    for side in [-1,1]:
        box(self,Vector3(side*9,0.02,0),Vector3(3.2,0.24,100),"concrete")
        box(self,Vector3(side*7.35,0.12,0),Vector3(0.16,0.08,100),"white")
    for z in range(-44,48,8):
        box(self,Vector3(0,0.03,z),Vector3(0.16,0.025,3.2),"yellow")
    for side in [-1,1]:
        for i in range(7):
            var z=-38+i*12
            _house(side*15.0,z,i)
        for z in range(-34,42,12):
            _tree(Vector3(side*10.8,0,z))
            _lamp(Vector3(side*7.0,0,z+4))
    _car(Vector3(-3.8,0.05,-8),0.0,"red")
    _car(Vector3(4.0,0.05,13),PI,"blue")
    _car(Vector3(-4.2,0.05,31),0.0,"white")
    _fence_line(-1,Vector3(-19,0,-13),Vector3(0,0,1),10)
    _fence_line(1,Vector3(19,0,7),Vector3(0,0,1),8)
    _street_details()

func _house(x,z,index):
    var root=Node3D.new()
    root.position=Vector3(x,0,z)
    add_child(root)
    var width=8.5 if index%2==0 else 7.5
    var depth=8.0
    var h=4.2+(index%3)*0.45
    var wall=["brick","stucco","blue","stucco"][index%4]
    box(root,Vector3(0,h/2,0),Vector3(width,h,depth),wall,true)
    box(root,Vector3(0,h+0.18,0),Vector3(width+0.35,0.35,depth+0.35),"roof")
    for xx in [-width*0.28,width*0.28]:
        box(root,Vector3(xx,2.65,-depth/2-0.035),Vector3(1.25,1.05,0.08),"glass")
        box(root,Vector3(xx,2.05,-depth/2-0.08),Vector3(1.5,0.12,0.18),"white")
    box(root,Vector3(0,1.15,-depth/2-0.07),Vector3(1.25,2.3,0.16),"wood")
    box(root,Vector3(0,0.12,-depth/2-0.55),Vector3(2.4,0.22,1.0),"concrete")
    for xx in [-width*0.4,width*0.4]:
        box(root,Vector3(xx,0.9,-depth/2-0.13),Vector3(0.12,1.8,0.12),"white")
    # Side windows and a porch awning make each home distinct.
    box(root,Vector3(width/2+0.04,2.4,0.8),Vector3(0.08,0.9,1.25),"glass")
    box(root,Vector3(0,3.8,-depth/2-0.6),Vector3(3.8,0.18,1.15),"roof")
    for xx in [-1.6,1.6]:
        box(root,Vector3(xx,1.7,-depth/2-0.85),Vector3(0.12,3.4,0.12),"white")

func _tree(p):
    cylinder(self,p+Vector3(0,1.35,0),0.22,2.7,"wood")
    for a in range(5):
        var ang=a*TAU/5.0
        var leaf=cylinder(self,p+Vector3(cos(ang)*0.65,2.9+0.18*(a%2),sin(ang)*0.65),0.62,0.7,"leaf")
        leaf.scale=Vector3(1.0,0.7,1.0)
    cylinder(self,p+Vector3(0,3.2,0),0.72,0.7,"leaf")

func _lamp(p):
    cylinder(self,p+Vector3(0,2.2,0),0.07,4.4,"black")
    box(self,p+Vector3(0,4.45,0),Vector3(0.7,0.16,0.28),"yellow")

func _car(p,rot,color):
    var root=Node3D.new()
    root.position=p
    root.rotation.y=rot
    add_child(root)
    box(root,Vector3(0,0.72,0),Vector3(2.05,0.72,4.2),color)
    box(root,Vector3(0,1.28,-0.18),Vector3(1.65,0.68,2.0),"glass")
    box(root,Vector3(0,0.32,2.12),Vector3(1.75,0.35,0.12),"black")
    for xx in [-1.04,1.04]:
        for zz in [-1.35,1.35]:
            var w=cylinder(root,Vector3(xx,0.38,zz),0.37,0.22,"rubber")
            w.rotation.z=PI/2
        box(root,Vector3(xx*0.94,0.8,-2.12),Vector3(0.3,0.18,0.08),"yellow")
    box(root,Vector3(0,0.75,-2.13),Vector3(1.5,0.2,0.08),"white")

func _fence_line(side,p,dir,count):
    for i in range(count):
        var q=p+dir*i*0.9
        box(self,q+Vector3(0,0.65,0),Vector3(0.12,1.3,0.12),"wood")
    box(self,p+dir*(count-1)*0.45+Vector3(0,0.35,0),Vector3(0.13,0.1,count*0.9),"wood")
    box(self,p+dir*(count-1)*0.45+Vector3(0,0.95,0),Vector3(0.13,0.1,count*0.9),"wood")

func _street_details():
    for z in range(-40,44,8):
        box(self,Vector3(-5.7,0.14,z),Vector3(1.0,0.22,0.7),"concrete")
        box(self,Vector3(5.7,0.14,z+3),Vector3(1.0,0.22,0.7),"concrete")

func _add_bounds():
    for z in [-50,50]:
        var wall=StaticBody3D.new()
        wall.position=Vector3(0,3.5,z)
        var shape=CollisionShape3D.new()
        var b=BoxShape3D.new()
        b.size=Vector3(100,7,1)
        shape.shape=b
        wall.add_child(shape)
        add_child(wall)
    for x in [-50,50]:
        var wall=StaticBody3D.new()
        wall.position=Vector3(x,3.5,0)
        var shape=CollisionShape3D.new()
        var b=BoxShape3D.new()
        b.size=Vector3(1,7,100)
        shape.shape=b
        wall.add_child(shape)
        add_child(wall)

func _build_player():
    var p=CharacterBody3D.new()
    p.name="Player"
    p.position=Vector3(0,0.1,2)
    p.set_script(PLAYER)
    add_child(p)

func _build_lighting():
    var sun=DirectionalLight3D.new()
    sun.rotation_degrees=Vector3(-48,-32,0)
    sun.light_energy=1.35
    sun.shadow_enabled=true
    add_child(sun)
    var env=WorldEnvironment.new()
    var e=Environment.new()
    e.background_mode=Environment.BG_SKY
    var sky=Sky.new()
    var sky_mat=ProceduralSkyMaterial.new()
    sky_mat.sky_top_color=Color("#47769a")
    sky_mat.sky_horizon_color=Color("#c4c6b8")
    sky_mat.ground_bottom_color=Color("#343c36")
    sky_mat.ground_horizon_color=Color("#9c9b88")
    sky.sky_material=sky_mat
    e.sky=sky
    e.ambient_light_source=Environment.AMBIENT_SOURCE_SKY
    e.ambient_light_energy=0.65
    e.tonemap_mode=Environment.TONE_MAPPER_FILMIC
    env.environment=e
    add_child(env)

func _build_hud():
    var layer=CanvasLayer.new()
    add_child(layer)
    var controls=Control.new()
    controls.set_script(preload("res://scripts/joystick_visual.gd"))
    controls.set_anchors_preset(Control.PRESET_FULL_RECT)
    controls.mouse_filter=Control.MOUSE_FILTER_IGNORE
    layer.add_child(controls)
    var panel=ColorRect.new()
    panel.color=Color(0.025,0.035,0.04,0.62)
    panel.position=Vector2(20,18)
    panel.size=Vector2(220,58)
    layer.add_child(panel)
    var label=Label.new()
    label.text="GROVE STREET  •  LOS SANTOS\nFREE ROAM  |  MOBILE DEMO"
    label.position=Vector2(32,25)
    label.add_theme_font_size_override("font_size",16)
    label.add_theme_color_override("font_color",Color("#f1e8d4"))
    panel.add_child(label)
    var hint=Label.new()
    hint.text="ЛЕВЫЙ СТИК — ДВИЖЕНИЕ     ПРАВАЯ ЧАСТЬ — ОБЗОР КАМЕРЫ"
    hint.anchor_left=0.5
    hint.anchor_top=1.0
    hint.anchor_right=0.5
    hint.anchor_bottom=1.0
    hint.offset_left=-300
    hint.offset_top=-42
    hint.offset_right=300
    hint.offset_bottom=-12
    hint.horizontal_alignment=HORIZONTAL_ALIGNMENT_CENTER
    hint.add_theme_font_size_override("font_size",13)
    hint.add_theme_color_override("font_color",Color("#ffffff"))
    layer.add_child(hint)
