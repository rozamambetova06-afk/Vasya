package com.grovestreet.demo

import android.app.Activity
import android.os.Bundle
import android.opengl.GLSurfaceView
import android.view.View
import android.view.MotionEvent
import android.widget.FrameLayout
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.Typeface
import android.content.pm.ActivityInfo
import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

class MainActivity : Activity() {
    private lateinit var game: GroveView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        game = GroveView(this)
        val root = FrameLayout(this)
        root.addView(game)
        root.addView(ControlOverlay(this, game.renderer))
        setContentView(root)
    }
    override fun onResume() { super.onResume(); if (::game.isInitialized) game.onResume() }
    override fun onPause() { if (::game.isInitialized) game.onPause(); super.onPause() }
}

class GroveView(activity: Activity) : GLSurfaceView(activity) {
    val renderer = GroveRenderer()
    init { setEGLContextClientVersion(2); setRenderer(renderer); renderMode = RENDERMODE_CONTINUOUSLY }
}

class ControlOverlay(context: android.content.Context, private val game: GroveRenderer) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var joyX = 0f; private var joyY = 0f; private var activeJoy = false
    private var lastX = 0f; private var run = false
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cy = height - 112f; val cx = 112f
        p.color = 0x55304050; c.drawCircle(cx, cy, 72f, p)
        p.color = 0x99A8C6D8.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 3f; c.drawCircle(cx, cy, 72f, p); p.style = Paint.Style.FILL
        val kx = if(activeJoy) cx + joyX*43f else cx; val ky = if(activeJoy) cy + joyY*43f else cy
        p.color = 0xBBDAF2FF.toInt(); c.drawCircle(kx, ky, 29f, p)
        val bx = width - 105f; val by = height - 105f
        p.color = if(run) 0xCC20BCEB.toInt() else 0x886080A0.toInt(); c.drawCircle(bx, by, 55f, p)
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.create("sans-serif", Typeface.BOLD); p.textSize = 17f
        c.drawText("БЕГ", bx, by+6f, p)
        p.textAlign = Paint.Align.LEFT; p.textSize = 13f; p.color = 0xCCFFFFFF.toInt()
        c.drawText("GROVE STREET", 24f, 34f, p)
        c.drawText("ПОВОРАЧИВАЙ КАМЕРУ ПРАВОЙ ЧАСТЬЮ ЭКРАНА", 24f, 54f, p)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i=e.actionIndex; val x=e.getX(i); val y=e.getY(i)
                if(x < width*0.42f && y > height*0.48f) { activeJoy=true; updateJoy(x,y) }
                else if(x > width*0.72f && y > height*0.55f) { run=true; game.running=true }
                else { lastX=x }
                invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if(activeJoy) updateJoy(e.getX(0),e.getY(0))
                val x=e.getX(e.actionIndex.coerceAtMost(e.pointerCount-1))
                if(!activeJoy && !run && lastX>width*0.42f) { game.cameraYaw += (x-lastX)*0.006f; lastX=x }
                invalidate(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                activeJoy=false; joyX=0f; joyY=0f; run=false; game.running=false; game.moveX=0f; game.moveY=0f; invalidate(); return true
            }
        }
        return true
    }
    private fun updateJoy(x:Float,y:Float) {
        val dx=x-112f; val dy=y-(height-112f); val len=max(1f,sqrt(dx*dx+dy*dy))
        joyX=(dx/len).coerceIn(-1f,1f); joyY=(dy/len).coerceIn(-1f,1f)
        game.moveX=joyX; game.moveY=joyY
    }
}

class GroveRenderer : GLSurfaceView.Renderer {
    @Volatile var moveX=0f; @Volatile var moveY=0f; @Volatile var running=false; @Volatile var cameraYaw=0f
    private var px=-7f; private var pz=0f; private var angle=0f
    private val projection=FloatArray(16); private val view=FloatArray(16); private val vp=FloatArray(16); private val model=FloatArray(16); private val mvp=FloatArray(16)
    private lateinit var shader: SimpleShader
    private var last=System.nanoTime()
    override fun onSurfaceCreated(gl:GL10?, config:EGLConfig?) {
        GLES20.glClearColor(0.48f,0.68f,0.82f,1f); GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        shader=SimpleShader()
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int) { GLES20.glViewport(0,0,w,h); Matrix.perspectiveM(projection,0,62f,w.toFloat()/h.coerceAtLeast(1),0.1f,140f) }
    override fun onDrawFrame(gl:GL10?) {
        val now=System.nanoTime(); val dt=((now-last)/1e9).toFloat().coerceIn(0f,0.05f); last=now
        val speed=if(running) 7.0f else 3.2f
        val forward=-moveY
        if(abs(moveX)+abs(forward)>0.08f) {
            val a=cameraYaw
            val dx=(moveX*cos(a.toDouble()) + forward*sin(a.toDouble())).toFloat()
            val dz=(forward*cos(a.toDouble()) - moveX*sin(a.toDouble())).toFloat()
            px=(px+dx*speed*dt).coerceIn(-24f,24f); pz=(pz+dz*speed*dt).coerceIn(-24f,24f)
            angle=atan2(dx,dz)
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val camX=px-sin((angle+cameraYaw).toDouble()).toFloat()*7f
        val camZ=pz-cos((angle+cameraYaw).toDouble()).toFloat()*7f
        Matrix.setLookAtM(view,0,camX,4.0f,camZ,px,1.1f,pz,0f,1f,0f)
        Matrix.multiplyMM(vp,0,projection,0,view,0)
        shader.use()
        // Grass base and neighborhood
        cube(0f,-0.35f,0f,90f,0.5f,90f,0.20f,0.34f,0.17f)
        // Cul-de-sac asphalt ring, sidewalk outer/inner bands
        ring(0f,0f,7.2f,11.0f,0.16f,0.19f,0.20f,0.22f)
        ring(0f,0f,11.0f,12.0f,0.52f,0.50f,0.44f,0.38f)
        ring(0f,0f,6.6f,7.2f,0.48f,0.46f,0.40f,0.32f)
        cube(0f,-0.02f,0f,12.8f,0.12f,12.8f,0.24f,0.39f,0.19f)
        // Straight street leading into the circle
        cube(0f,-0.02f,16f,8.0f,0.12f,15f,0.18f,0.19f,0.20f)
        cube(0f,0.02f,8.2f,0.14f,0.02f,2.4f,0.88f,0.78f,0.48f)
        // Houses around the Grove cul-de-sac
        house(-14f,-1f, -3f, 0.78f,0.70f,0.55f)
        house(-14f,-1f, 5f, 0.72f,0.66f,0.52f)
        house(14f,-1f,-4f,0.70f,0.72f,0.62f)
        house(14f,-1f, 5f,0.78f,0.68f,0.54f)
        house(-6f,-14f,15f,0.73f,0.69f,0.58f)
        house(7f,-14f,17f,0.70f,0.65f,0.52f)
        // Fences, trees, streetlights
        for(i in 0..7) {
            val z=-8f+i*2.2f
            cube(-18f,0.55f,z,0.12f,1.1f,0.12f,0.72f,0.66f,0.52f)
            cube(18f,0.55f,z,0.12f,1.1f,0.12f,0.72f,0.66f,0.52f)
        }
        tree(-19f,2f,-8f); tree(19f,2f,10f); tree(-10f,2f,19f); tree(12f,2f,22f)
        // Player character
        character()
    }
    private fun house(x:Float,y:Float,z:Float,r:Float,g:Float,b:Float) {
        cube(x,1.45f,z,6.2f,2.9f,5.0f,r,g,b)
        cube(x,3.15f,z,6.7f,0.35f,5.5f,0.22f,0.20f,0.20f)
        cube(x,0.85f,z-2.53f,1.0f,1.7f,0.08f,0.28f,0.19f,0.13f)
        cube(x-1.8f,1.9f,z-2.57f,0.95f,0.85f,0.07f,0.22f,0.55f,0.70f)
        cube(x+1.8f,1.9f,z-2.57f,0.95f,0.85f,0.07f,0.22f,0.55f,0.70f)
    }
    private fun tree(x:Float,y:Float,z:Float) {
        cube(x,1f,z,0.45f,2f,0.45f,0.30f,0.19f,0.10f)
        cube(x,3.0f,z,2.7f,3.0f,2.7f,0.10f,0.34f,0.14f)
        cube(x+0.7f,3.3f,z-0.4f,1.8f,2.0f,1.8f,0.12f,0.40f,0.16f)
    }
    private fun character() {
        val x=px; val z=pz
        cube(x,1.0f,z,0.62f,1.45f,0.38f,0.12f,0.20f,0.30f,angle)
        cube(x,1.95f,z,0.48f,0.48f,0.43f,0.48f,0.32f,0.22f,angle)
        cube(x-0.19f,0.28f,z,0.19f,0.62f,0.22f,0.10f,0.12f,0.16f,angle)
        cube(x+0.19f,0.28f,z,0.19f,0.62f,0.22f,0.10f,0.12f,0.16f,angle)
    }
    private fun cube(x:Float,y:Float,z:Float,sx:Float,sy:Float,sz:Float,r:Float,g:Float,b:Float,rot:Float=0f) {
        Matrix.setIdentityM(model,0); Matrix.translateM(model,0,x,y,z); Matrix.rotateM(model,0,Math.toDegrees(rot.toDouble()).toFloat(),0f,1f,0f); Matrix.scaleM(model,0,sx,sy,sz)
        Matrix.multiplyMM(mvp,0,vp,0,model,0); shader.draw(CUBE,mvp,r,g,b)
    }
    private fun ring(cx:Float,cz:Float,inner:Float,outer:Float,y:Float,r:Float,g:Float,b:Float) {
        val verts=ArrayList<Float>(); val steps=72
        for(i in 0 until steps) {
            val a=i*2*PI/steps; val n=(i+1)*2*PI/steps
            val x1=cos(a).toFloat(); val z1=sin(a).toFloat(); val x2=cos(n).toFloat(); val z2=sin(n).toFloat()
            verts.addAll(listOf(cx+x1*inner,y,cz+z1*inner,cx+x1*outer,y,cz+z1*outer,cx+x2*outer,y,cz+z2*outer,cx+x1*inner,y,cz+z1*inner,cx+x2*outer,y,cz+z2*outer,cx+x2*inner,y,cz+z2*inner))
        }
        Matrix.setIdentityM(model,0); Matrix.multiplyMM(mvp,0,vp,0,model,0); shader.draw(verts.toFloatArray(),mvp,r,g,b)
    }
    companion object {
        val CUBE=floatArrayOf(
            -0.5f,-0.5f,0.5f, 0.5f,-0.5f,0.5f, 0.5f,0.5f,0.5f, -0.5f,-0.5f,0.5f, 0.5f,0.5f,0.5f, -0.5f,0.5f,0.5f,
            0.5f,-0.5f,-0.5f, -0.5f,-0.5f,-0.5f, -0.5f,0.5f,-0.5f, 0.5f,-0.5f,-0.5f, -0.5f,0.5f,-0.5f, 0.5f,0.5f,-0.5f,
            -0.5f,-0.5f,-0.5f, -0.5f,-0.5f,0.5f, -0.5f,0.5f,0.5f, -0.5f,-0.5f,-0.5f, -0.5f,0.5f,0.5f, -0.5f,0.5f,-0.5f,
            0.5f,-0.5f,0.5f, 0.5f,-0.5f,-0.5f, 0.5f,0.5f,-0.5f, 0.5f,-0.5f,0.5f, 0.5f,0.5f,-0.5f, 0.5f,0.5f,0.5f,
            -0.5f,0.5f,0.5f, 0.5f,0.5f,0.5f, 0.5f,0.5f,-0.5f, -0.5f,0.5f,0.5f, 0.5f,0.5f,-0.5f, -0.5f,0.5f,-0.5f,
            -0.5f,-0.5f,-0.5f, 0.5f,-0.5f,-0.5f, 0.5f,-0.5f,0.5f, -0.5f,-0.5f,-0.5f, 0.5f,-0.5f,0.5f, -0.5f,-0.5f,0.5f
        )
    }
}
private class SimpleShader {
    private val program:Int
    private val pos:Int
    private val mvpLoc:Int
    private val colorLoc:Int
    init {
        val vs=compile(GLES20.GL_VERTEX_SHADER,"attribute vec4 aPosition; uniform mat4 uMVP; void main(){ gl_Position=uMVP*aPosition; }")
        val fs=compile(GLES20.GL_FRAGMENT_SHADER,"precision mediump float; uniform vec4 uColor; void main(){ gl_FragColor=uColor; }")
        program=GLES20.glCreateProgram(); GLES20.glAttachShader(program,vs); GLES20.glAttachShader(program,fs); GLES20.glLinkProgram(program)
        pos=GLES20.glGetAttribLocation(program,"aPosition"); mvpLoc=GLES20.glGetUniformLocation(program,"uMVP"); colorLoc=GLES20.glGetUniformLocation(program,"uColor")
    }
    fun use(){ GLES20.glUseProgram(program) }
    fun draw(vertices:FloatArray,matrix:FloatArray,r:Float,g:Float,b:Float) {
        val buf=ByteBuffer.allocateDirect(vertices.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer(); buf.put(vertices).position(0)
        GLES20.glEnableVertexAttribArray(pos); GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,12,buf)
        GLES20.glUniformMatrix4fv(mvpLoc,1,false,matrix,0); GLES20.glUniform4f(colorLoc,r,g,b,1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,vertices.size/3); GLES20.glDisableVertexAttribArray(pos)
    }
    private fun compile(type:Int,src:String):Int { val s=GLES20.glCreateShader(type); GLES20.glShaderSource(s,src); GLES20.glCompileShader(s); return s }
}
