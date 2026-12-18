extends Control

func _ready():
    mouse_filter=Control.MOUSE_FILTER_IGNORE
    queue_redraw()

func _draw():
    var center=Vector2(110,390)
    draw_circle(center,66,Color(0.02,0.03,0.04,0.28))
    draw_arc(center,66,0,TAU,64,Color(0.88,0.84,0.73,0.48),2.0,true)
    draw_circle(center,27,Color(0.86,0.83,0.74,0.18))
    draw_arc(center,27,0,TAU,48,Color(0.96,0.93,0.84,0.5),2.0,true)
    var look=Vector2(850,390)
    draw_circle(look,52,Color(0.02,0.03,0.04,0.16))
    draw_arc(look,52,0,TAU,64,Color(0.88,0.84,0.73,0.22),1.5,true)
