extends CharacterBody3D

const SPEED=5.2
const TURN_SPEED=8.0
var gravity=18.0
var camera_yaw=0.0
var camera_pitch=-0.18
var touch_look=-1
var last_touch=Vector2.ZERO
var walk_time=0.0
var body_root:Node3D
var camera:Camera3D
var stick_origin=Vector2(110,390)
var stick_vector=Vector2.ZERO

func _ready():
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

func _make_character():
    body_root=Node3D.new()
    add_child(body_root)
    _part(Vector3(0,1.0,0),Vector3(0.55,0.85,0.34),Color("#d8d1c0"))
    _part(Vector3(0,1.72,0),Vector3(0.38,0.42,0.36),Color("#a96e4c"),true)
    _part(Vector3(-0.17,0.43,0),Vector3(0.2,0.72,0.24),Color("#34404b"))
    _part(Vector3(0.17,0.43,0),Vector3(0.2,0.72,0.24),Color("#34404b"))
    _part(Vector3(-0.36,1.0,0),Vector3(0.18,0.72,0.2),Color("#d8d1c0"))
    _part(Vector3(0.36,1.0,0),Vector3(0.18,0.72,0.2),Color("#d8d1c0"))
    _part(Vector3(0,1.98,0),Vector3(0.43,0.12,0.42),Color("#202326"))
    _part(Vector3(0,0.06,0.08),Vector3(0.28,0.12,0.4),Color("#17191c"))

func _part(pos,size,color,round=false):
    var mesh=CapsuleMesh.new() if round else BoxMesh.new()
    if round:
        mesh.radius=0.19
        mesh.height=0.42
    else:
        mesh.size=size
    var mi=MeshInstance3D.new()
    mi.mesh=mesh
    mi.position=pos
    var m=StandardMaterial3D.new()
    m.albedo_color=color
    m.roughness=0.88
    mi.material_override=m
    body_root.add_child(mi)

func _physics_process(delta):
    var input=Vector2(
        Input.get_action_strength("move_right")-Input.get_action_strength("move_left"),
        Input.get_action_strength("move_back")-Input.get_action_strength("move_forward")
    )
    if stick_vector.length()>0.12:
        input=stick_vector
    input=input.limit_length(1.0)
    var cam_basis= camera.global_transform.basis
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
        body_root.position.y=abs(sin(walk_time))*0.055
    else:
        velocity.x=move_toward(velocity.x,0,delta*18)
        velocity.z=move_toward(velocity.z,0,delta*18)
        body_root.position.y=move_toward(body_root.position.y,0,delta*0.3)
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
    elif event is InputEventScreenTouch and not event.pressed:
        stick_vector=Vector2.ZERO
