extends CharacterBody3D

const SPEED=5.2
const TURN_SPEED=8.0
var gravity=18.0
var touch_look=-1
var last_touch=Vector2.ZERO
var walk_time=0.0
var body_root:Node3D
var camera:Camera3D
var stick_vector=Vector2.ZERO
var left_leg:Node3D
var right_leg:Node3D
var left_arm:Node3D
var right_arm:Node3D

func _ready():
    var save=ConfigFile.new()
    if save.load("user://progress.cfg")==OK:
        position=save.get_value("game","player_position",Vector3(0,0.1,2))
    var collider=CollisionShape3D.new()
    var capsule=CapsuleShape3D.new()
    capsule.radius=0.34
    capsule.height=2.05
    collider.shape=capsule
    collider.position.y=1.0
    add_child(collider)
    _make_character()
    var pivot=Node3D.new()
    pivot.position=Vector3(0,1.55,0)
    add_child(pivot)
    camera=Camera3D.new()
    camera.position=Vector3(0,2.2,6.6)
    camera.fov=72
    pivot.add_child(camera)
    camera.look_at(Vector3(0,0.5,0))
    camera.current=true

func _material(color):
    var m=StandardMaterial3D.new()
    m.albedo_color=color
    m.roughness=0.82
    return m

func _box(parent,pos,size,color):
    var mesh=BoxMesh.new()
    mesh.size=size
    var mi=MeshInstance3D.new()
    mi.mesh=mesh
    mi.position=pos
    mi.material_override=_material(color)
    parent.add_child(mi)
    return mi

func _capsule(parent,pos,radius,height,color):
    var mesh=CapsuleMesh.new()
    mesh.radius=radius
    mesh.height=height
    var mi=MeshInstance3D.new()
    mi.mesh=mesh
    mi.position=pos
    mi.material_override=_material(color)
    parent.add_child(mi)
    return mi

func _limb(pos,size,color,foot=false):
    var pivot=Node3D.new()
    pivot.position=pos
    body_root.add_child(pivot)
    _box(pivot,Vector3(0,-size.y*0.48,0),size,color)
    if foot:
        _box(pivot,Vector3(0,-size.y+0.06,0.08),Vector3(size.x*1.35,0.15,size.z*1.65),Color("#17191c"))
    return pivot

func _make_character():
    body_root=Node3D.new()
    add_child(body_root)
    _box(body_root,Vector3(0,1.13,0),Vector3(0.58,0.82,0.34),Color("#d8d1c0"))
    _box(body_root,Vector3(0,1.55,0),Vector3(0.46,0.16,0.38),Color("#c4bcae"))
    _capsule(body_root,Vector3(0,1.78,0),0.19,0.42,Color("#a96e4c"))
    _box(body_root,Vector3(0,2.0,0),Vector3(0.43,0.12,0.43),Color("#202326"))
    # Face details and a small brim make the silhouette readable from the camera.
    _box(body_root,Vector3(-0.075,1.81,0.174),Vector3(0.045,0.045,0.025),Color("#17191c"))
    _box(body_root,Vector3(0.075,1.81,0.174),Vector3(0.045,0.045,0.025),Color("#17191c"))
    _box(body_root,Vector3(0,1.72,0.19),Vector3(0.07,0.025,0.025),Color("#6b392c"))
    _box(body_root,Vector3(0,2.04,0.04),Vector3(0.54,0.07,0.5),Color("#17191c"))
    left_leg=_limb(Vector3(-0.17,0.78,0),Vector3(0.22,0.78,0.24),Color("#34404b"),true)
    right_leg=_limb(Vector3(0.17,0.78,0),Vector3(0.22,0.78,0.24),Color("#34404b"),true)
    left_arm=_limb(Vector3(-0.37,1.42,0),Vector3(0.19,0.7,0.2),Color("#d8d1c0"))
    right_arm=_limb(Vector3(0.37,1.42,0),Vector3(0.19,0.7,0.2),Color("#d8d1c0"))
    _capsule(left_arm,Vector3(0,-0.72,0),0.085,0.2,Color("#a96e4c"))
    _capsule(right_arm,Vector3(0,-0.72,0),0.085,0.2,Color("#a96e4c"))

func _physics_process(delta):
    var input=Vector2(
        Input.get_action_strength("move_right")-Input.get_action_strength("move_left"),
        Input.get_action_strength("move_back")-Input.get_action_strength("move_forward")
    )
    if stick_vector.length()>0.12:
        input=stick_vector
    input=input.limit_length(1.0)
    var cam_basis=camera.global_transform.basis
    var forward=-cam_basis.z
    forward.y=0
    forward=forward.normalized()
    var right=cam_basis.x
    right.y=0
    right=right.normalized()
    var direction=(right*input.x+forward*(-input.y)).normalized()
    if direction.length()>0.05:
        velocity.x=direction.x*SPEED
        velocity.z=direction.z*SPEED
        var target=atan2(direction.x,direction.z)
        body_root.rotation.y=lerp_angle(body_root.rotation.y,target,delta*TURN_SPEED)
        walk_time+=delta*10.0
        body_root.position.y=abs(sin(walk_time))*0.035
        left_leg.rotation.x=sin(walk_time)*0.48
        right_leg.rotation.x=-sin(walk_time)*0.48
        left_arm.rotation.x=-sin(walk_time)*0.32
        right_arm.rotation.x=sin(walk_time)*0.32
    else:
        velocity.x=move_toward(velocity.x,0,delta*18)
        velocity.z=move_toward(velocity.z,0,delta*18)
        body_root.position.y=move_toward(body_root.position.y,0,delta*0.3)
        left_leg.rotation.x=lerp(left_leg.rotation.x,0.0,delta*8.0)
        right_leg.rotation.x=lerp(right_leg.rotation.x,0.0,delta*8.0)
        left_arm.rotation.x=lerp(left_arm.rotation.x,0.0,delta*8.0)
        right_arm.rotation.x=lerp(right_arm.rotation.x,0.0,delta*8.0)
    if not is_on_floor():
        velocity.y-=gravity*delta
    else:
        velocity.y=0
    move_and_slide()

func _input(event):
    if event is InputEventScreenTouch:
        if event.pressed and event.position.x>get_viewport().size.x*0.48:
            touch_look=event.index
            last_touch=event.position
        elif not event.pressed:
            if event.index==touch_look:
                touch_look=-1
            if event.position.x<get_viewport().size.x*0.55:
                stick_vector=Vector2.ZERO
    elif event is InputEventScreenDrag:
        if event.index==touch_look:
            var d=event.position-last_touch
            camera.rotation.y-=d.x*0.004
            camera.rotation.x=clamp(camera.rotation.x-d.y*0.003,-0.75,0.35)
            last_touch=event.position
        elif event.position.x<get_viewport().size.x*0.48:
            stick_vector=(event.position-Vector2(110,390))/75.0
            stick_vector=stick_vector.limit_length(1.0)

func _exit_tree():
    var save=ConfigFile.new()
    save.set_value("game","player_position",global_position)
    save.save("user://progress.cfg")
