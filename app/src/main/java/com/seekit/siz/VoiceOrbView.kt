package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

/** Native Canvas port of Jakub Antalik's MIT-licensed thinking-orbs engine. */
class VoiceOrbView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    enum class State { LISTENING, BREATHING, SEARCHING, WORKING, CONNECTING, SOLVING, COMPOSING }
    private data class Dot(var x: Double, var y: Double, var z: Double, var r: Double, var white: Double, var a: Double = 1.0)
    private data class Line(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val white: Double, val a: Double, val w: Double)
    private data class Frame(val dots: MutableList<Dot> = mutableListOf(), val lines: MutableList<Line> = mutableListOf())
    private data class P3(val x: Double, val y: Double, val z: Double)
    private data class Move(val axis: Int, val lo: Double, val hi: Double, val angle: Double)

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private var state = State.BREATHING
    private var startNanos = System.nanoTime()
    private val visibleBounds = android.graphics.Rect()
    // Constant geometry, computed once instead of every 33ms frame.
    private val RUBIK_MOVES = (0 until 14).map { i -> val axis = min(2, floor(hash(i.toDouble(), 2.3) * 3).toInt()); val lo = -1 + .5 * min(3, floor(hash(i.toDouble(), 5.9) * 4).toInt()); Move(axis, lo, lo + .5, (if (hash(i.toDouble(), 7.7) < .5) 1 else -1) * PI / 2) }
    private val WEB_FIB = (0 until 41).map { fib(it, 41) }
    private val RIBBON_FIB = (0 until 38).map { fib(it, 38) }

    init {
        contentDescription = "Siz status orb"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun setState(value: State) {
        if (state != value) {
            state = value
            startNanos = System.nanoTime()
            contentDescription = "Siz ${value.name.lowercase()}"
            invalidate()
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setAudioLevel(rmsDb: Float) = Unit

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toDouble()
        if (size <= 1.0) return
        val t = if (ValueAnimator.areAnimatorsEnabled()) (System.nanoTime() - startNanos) / 1_000_000_000.0 else 0.0
        val frame = when (state) {
            State.LISTENING -> wave(size, t)
            State.BREATHING -> ribbon(size, t, true)
            State.SEARCHING -> globe(size, t)
            State.WORKING -> orbits(size, t)
            State.CONNECTING -> web(size, t)
            State.SOLVING -> rubik(size, t)
            State.COMPOSING -> ribbon(size, t, false)
        }
        val ox = (width - size) / 2.0
        val oy = (height - size) / 2.0
        frame.lines.forEach { line ->
            linePaint.color = ink(line.white, line.a)
            linePaint.strokeWidth = line.w.toFloat()
            canvas.drawLine((line.x1 + ox).toFloat(), (line.y1 + oy).toFloat(), (line.x2 + ox).toFloat(), (line.y2 + oy).toFloat(), linePaint)
        }
        // In-place sort: filter+sortedBy allocated two lists every frame.
        frame.dots.sortBy { it.z }
        frame.dots.forEach { dot ->
            if (dot.a < .02) return@forEach
            dotPaint.color = ink(dot.white, dot.a)
            canvas.drawCircle((dot.x + ox).toFloat(), (dot.y + oy).toFloat(), max(.3, dot.r).toFloat(), dotPaint)
        }
        val screenOn = display?.state != android.view.Display.STATE_OFF
        if (ValueAnimator.areAnimatorsEnabled() && isShown && windowVisibility == VISIBLE && alpha > 0f && screenOn && getGlobalVisibleRect(visibleBounds)) {
            postInvalidateDelayed(if (state == State.BREATHING) 150L else 33L)
        }
    }

    private val darkTheme = SizTheme.isDark(context)

    private fun ink(white: Double, alpha: Double): Int {
        // Dark glass: light dots. Light glass: invert so the orb stays visible.
        val level = if (darkTheme) 1.0 - white.coerceIn(0.0, 1.0) else white.coerceIn(0.0, 1.0)
        val gray = (level * 255).roundToInt()
        return Color.argb((alpha.coerceIn(0.0, 1.0) * 255).roundToInt(), gray, gray, gray)
    }

    private fun wave(size: Double, t: Double): Frame {
        val clock = t * 4.388
        val frame = Frame(); val r = size * .437; val project = projector(clock * .18, .38, size / 2, size / 2, 1.0); val scale = radiusScale(size)
        for (ring in 0..9) {
            val lat = -PI / 2 + ring / 9.0 * PI; val cosLat = cos(lat); val sinLat = sin(lat)
            val w = .62 * sin(clock * 2.1 - ring * .52) + .38 * sin(clock * 1.27 + ring * .83)
            val rr = r * (.88 + .105 * w); val count = max(1, round(abs(cosLat) * 23).toInt())
            for (j in 0 until count) {
                val lon = j / count.toDouble() * 2 * PI; val p = project(cosLat * cos(lon) * rr, sinLat * rr, cosLat * sin(lon) * rr)
                val depth = (p.z / r + 1) / 2; val crest = max(0.0, w)
                frame.dots += Dot(p.x, p.y, p.z, (.6 + 1.7 * depth) * (1 + .4 * crest) * scale, .66 - .56 * depth - .1 * crest)
            }
        }
        return frame
    }

    private fun globe(size: Double, t: Double): Frame {
        val clock = t * 2.015
        val frame = Frame(); val radius = size * .41; val spin = .5; val project = projector(clock * spin, .4 + .06 * sin(clock * .35), size / 2, size / 2, radius); val scan = clock * 5.396; val scale = radiusScale(size)
        for (li in 0..11) {
            val lat = -PI / 2 + li / 11.0 * PI; val c = cos(lat); val s = sin(lat); val count = max(1, round(abs(c) * 29).toInt())
            for (j in 0 until count) {
                val lon = j / count.toDouble() * 2 * PI; val p = project(c * cos(lon), s, c * sin(lon)); val depth = (p.z + 1) / 2
                val d = atan2(sin(lon + clock * spin - scan), cos(lon + clock * spin - scan)); val boost = exp(-(d * d) / .18) * max(0.0, p.z)
                frame.dots += Dot(p.x, p.y, p.z, (.69 + 1.955 * depth + 1.15 * boost) * scale, .62 - .54 * depth, .45 + .55 * min(1.0, boost))
            }
        }
        return frame
    }

    private fun orbits(size: Double, t: Double): Frame {
        val clock = t * 1.885
        val frame = Frame(); val radius = size * .41; val project = projector(clock * .12, .3, size / 2, size / 2, 1.0); val scale = radiusScale(size)
        repeat(12) { orb ->
            val h1 = hash(orb.toDouble(), 1.7); val h2 = hash(orb.toDouble(), 5.2); val h3 = hash(orb.toDouble(), 8.9); val ro = radius * (.45 + .52 * h1)
            val theta = h1 * 2 * PI; val phi = acos(2 * h2 - 1); val nx = sin(phi) * cos(theta); val ny = cos(phi); val nz = sin(phi) * sin(theta)
            var ux = -ny; var uy = nx; val ul = max(1e-6, hypot(ux, uy)); ux /= ul; uy /= ul
            val vx = -nz * uy; val vy = nz * ux; val vz = nx * uy - ny * ux; val speed = (.25 + .55 * h3) * if (h3 > .5) 1 else -1
            repeat(40) { k ->
                val a = k / 40.0 * 2 * PI; val p = project((ux * cos(a) + vx * sin(a)) * ro, (uy * cos(a) + vy * sin(a)) * ro, vz * sin(a) * ro); val depth = (p.z / ro + 1) / 2
                frame.dots += Dot(p.x, p.y, p.z, .9 * scale, .72, .5 * (.4 + .6 * depth))
            }
            repeat(3) { m ->
                val a = clock * speed + m / 3.0 * 2 * PI + h2 * 6; val p = project((ux * cos(a) + vx * sin(a)) * ro, (uy * cos(a) + vy * sin(a)) * ro, vz * sin(a) * ro); val depth = (p.z / ro + 1) / 2
                frame.dots += Dot(p.x, p.y, p.z, (1.2 + 1.6 * depth) * scale, .3 - .22 * depth)
            }
        }
        return frame
    }

    private fun rubik(size: Double, t: Double): Frame {
        val clock = t * 1.82
        val frame = Frame(); val radius = size * .41; val project = projector(clock * .55, .35 + .1 * sin(clock * .9), size / 2, size / 2, radius)
        val moves = RUBIK_MOVES
        val tc = clock % (2 * moves.size * .42 + 1.2); val amount = DoubleArray(moves.size); var active = -1
        if (tc < 2 * moves.size * .42) { val slot = floor(tc / .42).toInt(); val p = (tc - slot * .42) / .42; val eased = 1 - (1 - min(1.0, p / .7)).pow(3)
            if (slot < moves.size) { for (i in 0 until slot) amount[i] = 1.0; amount[slot] = eased; active = slot } else { val u = 2 * moves.size - 1 - slot; for (i in 0 until u) amount[i] = 1.0; amount[u] = 1 - eased; active = u } }
        val scale = radiusScale(size)
        for (li in 0..9) { val lat = -PI / 2 + li / 9.0 * PI; val c = cos(lat); val s = sin(lat); val count = max(1, round(abs(c) * 24).toInt())
            repeat(count) { j -> var x = c * cos(j / count.toDouble() * 2 * PI); var y = s; var z = c * sin(j / count.toDouble() * 2 * PI); var inActive = false
                moves.forEachIndexed { i, move -> if (amount[i] > 0) { val coord = if (move.axis == 0) x else if (move.axis == 1) y else z; if (coord >= move.lo && coord < move.hi) { if (i == active) inActive = true; val ca = cos(move.angle * amount[i]); val sa = sin(move.angle * amount[i]); when (move.axis) { 0 -> { val y2 = y * ca - z * sa; z = y * sa + z * ca; y = y2 }; 1 -> { val x2 = x * ca + z * sa; z = -x * sa + z * ca; x = x2 }; else -> { val x2 = x * ca - y * sa; y = x * sa + y * ca; x = x2 } } } } }
                val p = project(x, y, z); val depth = (p.z + 1) / 2; frame.dots += Dot(p.x, p.y, p.z, (.63 + 1.785 * depth + if (inActive) .315 else 0.0) * scale, .62 - .54 * depth - (if (inActive) .14 else 0.0)) }
        }
        return frame
    }

    private fun web(size: Double, t: Double): Frame {
        val clock = t * 3.315
        val frame = Frame(); val radius = size * .4; val project = projector(clock * .12, .32, size / 2, size / 2, radius); val scale = radiusScale(size)
        val nodes = (0 until 41).map { i -> val d = WEB_FIB[i]; val x = d.x + .3 * (noise(i * .31 + 9, clock * .24) - .5) * 2; val y = d.y + .3 * (noise(i * .53 + 27, clock * .21) - .5) * 2; val z = d.z + .3 * (noise(i * .77 + 55, clock * .27) - .5) * 2; val l = sqrt(x*x + y*y + z*z); P3(x/l, y/l, z/l) }
        for (i in nodes.indices) for (j in i + 1 until nodes.size) { val a = nodes[i]; val b = nodes[j]; val dist = sqrt((a.x-b.x).pow(2) + (a.y-b.y).pow(2) + (a.z-b.z).pow(2)); if (dist < .72) { val p1 = project(a.x,a.y,a.z); val p2 = project(b.x,b.y,b.z); val depth = ((p1.z+p2.z)/2+1)/2; frame.lines += Line(p1.x,p1.y,p2.x,p2.y,.42,(1-dist/.72)*(.3+.55*depth),max(.6,.8*scale)) } }
        nodes.forEachIndexed { i, n -> val p = project(n.x,n.y,n.z); val depth=(p.z+1)/2; val pulse=1+.25*sin(clock*1.4+i*2.7); frame.dots += Dot(p.x,p.y,p.z,(1.33+1.71*depth)*pulse*scale,.55-.45*depth) }
        repeat(7) { s -> val seg=floor(clock*.55+s*7.31); val a=floor(hash(seg,s*3.1+1.7)*41).toInt(); val b=floor(hash(seg,s*5.7+4.2)*41).toInt(); if(a!=b){ val f=frac(clock*.55+s*7.31); val q=P3(lerp(nodes[a].x,nodes[b].x,f),lerp(nodes[a].y,nodes[b].y,f),lerp(nodes[a].z,nodes[b].z,f)); val l=sqrt(q.x*q.x+q.y*q.y+q.z*q.z); val p=project(q.x/l,q.y/l,q.z/l); val depth=(p.z+1)/2; frame.dots += Dot(p.x,p.y,p.z,(1.995+1.71*depth)*scale,.05,.5+.5*depth) } }
        return frame
    }

    private fun ribbon(size: Double, t: Double, faceOn: Boolean): Frame {
        val clock = t * if (faceOn) 3.24 else 2.34
        val wobMul = if (faceOn) .368 else 1.0
        val frame=Frame(); val radius=size*.39; val tilt=.3; val project=projector(0.0,tilt,size/2,size/2,1.0); val scale=radiusScale(size)
        if (!faceOn) repeat(38){i-> val d=RIBBON_FIB[i]; val p=project(d.x*radius,d.y*radius,d.z*radius); val depth=(p.z/radius+1)/2; frame.dots+=Dot(p.x,p.y,p.z,.68*scale,.78,.1+.22*depth)}
        val ta=if(faceOn)-tilt else .55; val ux=1.0; val uz=0.0; val vx=0.0; val vy=cos(ta); val vz=sin(ta); val nx=-uz*vy; val ny=uz*vx-ux*vz; val nz=ux*vy; val baseR=if(faceOn)radius/(1+.85*.23*wobMul) else radius
        val lanes = if (faceOn) 11 else 12
        repeat(lanes){ lane-> val off0=(lane-(lanes-1)/2.0)*.075; val edge=abs(lane-(lanes-1)/2.0)/max(1.0,(lanes-1)/2.0); repeat(44){k-> val a=k/44.0*2*PI; val wob=(.16*sin(a*3-clock*1.7+lane*.22)+.07*sin(a*5+clock*1.1))*wobMul; val radial=if(faceOn)1+wob else 1.0; val off=if(faceOn)off0 else off0+wob; val x=ux*cos(a)+vx*sin(a)+nx*off; val y=vy*sin(a)+ny*off; val z=uz*cos(a)+vz*sin(a)+nz*off; val l=sqrt(x*x+y*y+z*z); val rr=baseR*radial; val p=project(x/l*rr,y/l*rr,z/l*rr); val depth=(p.z/radius+1)/2; val radiusMul=if(faceOn).956 else .85; frame.dots+=Dot(p.x,p.y,p.z,(1.1+1.7*depth)*radiusMul*(1-.25*edge)*scale,.52-.44*depth+.18*edge,.4+.6*depth) } }
        return frame
    }

    private fun projector(yaw:Double, tilt:Double, cx:Double, cy:Double, scale:Double):(Double,Double,Double)->P3 { val st=sin(tilt); val ct=cos(tilt); val sy=sin(yaw); val cyw=cos(yaw); return{x,y,z-> val x1=x*cyw+z*sy; val z1=-x*sy+z*cyw; val y1=y*ct-z1*st; P3(cx+x1*scale,cy-y1*scale,y*st+z1*ct)} }
    private fun radiusScale(size:Double)= (size/300.0).pow(.6)
    private fun hash(a:Double,b:Double):Double { val h=sin(a*12.9898+b*78.233)*43758.5453; return h-floor(h) }
    private fun frac(x:Double)=x-floor(x)
    private fun lerp(a:Double,b:Double,f:Double)=a+(b-a)*f
    private fun fib(i:Int,n:Int):P3 { val golden=PI*(3-sqrt(5.0)); val y=1-2*(i+.5)/n; val r=sqrt(1-y*y); val a=i*golden; return P3(r*cos(a),y,r*sin(a)) }
    private fun noise(x:Double,y:Double):Double { val xi=floor(x); val yi=floor(y); var fx=x-xi; var fy=y-yi; fx=fx*fx*(3-2*fx); fy=fy*fy*(3-2*fy); val a=hash(xi,yi); val b=hash(xi+1,yi); val c=hash(xi,yi+1); val d=hash(xi+1,yi+1); return a+(b-a)*fx+(c-a)*fy+(a-b-c+d)*fx*fy }
}
