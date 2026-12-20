package org.lichtkreis.rss

import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.*

// Design coordinates only. Paths and shaders are rasterized by the destination
// canvas. Fluent uses moving strips or a single still per window size.
private const val W=1200f
private const val H=1200f
private fun Int.tint(alpha:Int)=(this and 0xffffff) or (alpha.coerceIn(0,255) shl 24)
private fun fill(color:Int)=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply{this.color=color}
private fun gradient(x:Float,y:Float,x2:Float,y2:Float,vararg colors:Int,repeat:Boolean=false)=fill(Color.BLACK).apply{
    shader=LinearGradient(x,y,x2,y2,colors,null,if(repeat)Shader.TileMode.REPEAT else Shader.TileMode.CLAMP)
}
private class Plate {
    private val layers=ArrayList<Pair<Path,Paint>>()
    fun path(paint:Paint,shape:Path){layers.add(shape to paint)}
    fun rect(paint:Paint){path(paint,Path().apply{addRect(0f,0f,W,H,Path.Direction.CW)})}
    fun glow(x:Float,y:Float,r:Float,color:Int){
        val brush=fill(Color.BLACK)
        brush.shader=RadialGradient(x,y,r,color,color.tint(0),Shader.TileMode.CLAMP)
        path(brush,Path().apply{addCircle(x,y,r,Path.Direction.CW)})
    }
    fun verticalRange():RectF{
        val box=RectF();val out=RectF()
        for((path,_) in layers){
            // compileSdk 35 deprecates this overload but exposes no replacement.
            @Suppress("DEPRECATION")
            path.computeBounds(box,true)
            out.union(box)
        }
        return out
    }
    fun draw(c:Canvas){
        var i=0
        while(i<layers.size){
            val pair=layers[i++]
            c.drawPath(pair.first,pair.second)
        }
    }
}

private class Wallpaper(val look:Metro,val ratio:Float) {
    private val base=Plate()
    private val front=Plate()
    private val bands=Array(2){Plate()}
    private val accent=look.accent
    private val routes=ArrayList<PathMeasure>()
    private val point=FloatArray(2)
    private val beacon=fill(Color.WHITE)
    init{
        if(look.fluent)fluent() else when(look.metroArt){
            1->skyline()
            2->transit()
            3->prism()
            4->mosaic()
            else->base.rect(fill(Color.BLACK))
        }
    }
    private fun fluent(){
        val mode=look.backdrop
        val colors=when(mode){
            1->intArrayOf(0x061527,0x0a2c42,0x17153a,0x050d1c)
            2->intArrayOf(0x161732,0x523c78,0xd98686,0x221634)
            3->intArrayOf(0x06080d,0x111821,0x121b28,0x04060a)
            else->intArrayOf(0x060d24,0x132f62,0x172451,0x070e22)
        }
        base.rect(gradient(0f,0f,0f,H,*colors.map{it.tint(255)}.toIntArray()))
        if(mode<2){
            base.glow(240f,620f,580f,accent.tint(66))
            base.glow(1030f,440f,650f,0x695941ff)
            base.glow(720f,900f,480f,0x443032ff)
            if(look.strength>0 && look.opacity>0)for(i in 0..1)silk(i,mode==1)
        }else if(mode==2){
            base.glow(802f,618f,522f,0xfff89368.toInt())
            base.glow(802f,650f,200f,0xffffe5ac.toInt())
            for(i in 0..6){
                val y=640f+i*94f
                val hill=Path().apply{
                    moveTo(-12f,y);cubicTo(350f,y-312f,550f,y+285f,1220f,y-231f-i*20f)
                    lineTo(1220f,1220f);lineTo(-12f,1220f);close()
                }
                base.path(gradient(0f,y-198f,210f,y+225f,Color.rgb(167-i*19,96-i*11,138-i*13),Color.rgb(43-i*6,32-i*4,85-i*9)),hill)
                base.path(fill(0x29ffcca2).apply{style=Paint.Style.STROKE;strokeWidth=1.2f},hill)
            }
        }else{
            base.glow(960f,390f,650f,0x4a6085b1)
            for(i in 0..11){
                val x=390f+i*83
                val fold=Path().apply{
                    moveTo(x,-60f);cubicTo(x+665f,402f,x-764f,600f,x-184f,1260f)
                    lineTo(1300f,1260f);lineTo(1300f,-60f);close()
                }
                base.path(gradient(0f,0f,482f,H,0xff090d14.toInt(),0xff303d50.toInt(),0xff070c14.toInt(),0xff182332.toInt()),fold)
                base.path(gradient(0f,0f,0f,H,0x005a7298,0x749eafc8,0x00476178).apply{
                    style=Paint.Style.STROKE;strokeWidth=1.25f},fold)
            }
        }
        (if(mode<2)base else front).rect(gradient(0f,0f,0f,H,0x47000614,0x00000614,0x00000614,0x57030814))
    }
    // Two complete periods are joined in one path. Translation wraps in the
    // unused margin so the screen never sees a texture seam.
    private fun silk(layer:Int,aurora:Boolean){
        val plate=bands[layer]
        val period=if(layer==0)1.34f*W else 1.12f*W
        val strength=.58f+.005f*look.strength
        val opacity=look.opacity/100f*min(1f,look.strength/85f)
        val palette=when{
            aurora && layer==0->intArrayOf(0x51ffe4,0x49d6ff,0x8974ff,0x51ffe4)
            aurora->intArrayOf(0xb083ff,0x72ffe7,0x27adfa,0xb083ff)
            layer==0->intArrayOf(0x847aff,0x3beaff,0x5694ff,0x847aff)
            else->intArrayOf(0x67dbff,0xd0bcff,accent,0x67dbff)
        }
        val light=gradient(0f,0f,period,0f,*palette.map{it.tint(255)}.toIntArray(),repeat=true)
        fun y(x:Float,t:Double):Float{
            val u=x/period*2*PI+layer*2.18
            val center=(if(aurora)-30 else 12)+sin(u)*48+sin(2*u+.7)*13+layer*16
            val fold=if(aurora)-130+sin(3*u)*28 else 18+70*sin(u+1.8)+26*sin(2*u+.3)
            return 600f+(center+fold*t+sin(2*u+t*1.4)*t*14).toFloat()*strength*2.34f
        }
        fun edge(shape:Path,t:Double,reverse:Boolean=false){
            val dx=period/48f*(if(reverse)-1 else 1)
            var x=if(reverse)period else -period
            if(reverse)shape.lineTo(x,y(x,t)) else shape.moveTo(x,y(x,t))
            repeat(96){
                val b=x+dx
                val ya=y(x,t);val yb=y(b,t)
                shape.cubicTo(x+dx/3,ya+(yb-y(x-dx,t))/6,b-dx/3,yb-(y(b+dx,t)-ya)/6,b,yb)
                x=b
            }
        }
        for(i in 1..14){
            val f=i/14.0
            val shape=Path()
            edge(shape,-f*(if(aurora).18 else .36))
            edge(shape,f*(if(aurora)1.4 else 1.0),true);shape.close()
            plate.path(Paint(light).apply{alpha=(opacity*if(aurora)16 else 14).roundToInt()},shape)
        }
        if(aurora){
            // Feathered shafts follow the curtain, with no pixel-sized sampling grid.
            for(i in 0..2){
                val path=Path()
                val rng=java.util.Random(76L+i)
                repeat(144){
                    val start=rng.nextFloat()*period
                    val h=y(start,0.0)
                    for(x in floatArrayOf(start-period,start)){
                        path.moveTo(x,h);path.lineTo(x+period*.023f,h-215f-rngForHeight(start))
                    }
                }
                plate.path(gradient(0f,170f,0f,690f,0x005bf1ed,0x1279fff7,0x005bf1ed).apply{
                    style=Paint.Style.STROKE;strokeWidth=1.8f+2*i;alpha=(opacity*128).toInt()},path)
            }
        }else{
            for(i in 0..9){
                val shape=Path();edge(shape,i*.073)
                plate.path(Paint(light).apply{
                    style=Paint.Style.STROKE;strokeWidth=if(i==0)3.5f else 1.25f
                    alpha=(opacity*(if(i==0)235 else 85-i*7)).toInt()
                },shape)
                if(i==0)plate.path(fill(0xd8f7ff.tint((opacity*200).toInt())).apply{style=Paint.Style.STROKE;strokeWidth=1.25f},shape)
            }
        }
        val rng=java.util.Random(826L+layer)
        repeat(3){i->
            val dots=Path()
            repeat(32){
                val x=rng.nextFloat()*period;val h=y(x,0.0)+(rng.nextFloat()-.5f)*530
                for(xx in floatArrayOf(x-period,x))dots.addOval(xx-1.2f-i*.7f,h-(1.2f+i*.7f)*ratio,xx+1.2f+i*.7f,h+(1.2f+i*.7f)*ratio,Path.Direction.CW)
            }
            plate.path(fill(0xd1f0ff.tint((opacity*(45+i*33)).toInt())),dots)
        }
    }
    private fun rngForHeight(x:Float)=55f*sin(x*.57f)
    private fun skyline(){
        base.rect(gradient(0f,0f,0f,H,0xff030712.toInt(),0xff101f37.toInt(),0xff38517a.toInt(),0xff0c1626.toInt()))
        base.glow(830f,744f,665f,accent.tint(158))
        base.glow(815f,470f,190f,accent.tint(90))
        base.path(fill(0xfff4f9ff.toInt()),Path().apply{addOval(745f,470f-70*ratio,885f,470f+70*ratio,Path.Direction.CW)})
        val rng=java.util.Random(236)
        val stars=Path()
        repeat(80){
            val x=rng.nextFloat()*W;val y=rng.nextFloat()*545
            stars.addRect(x,y,x+2.2f,y+2.2f*ratio,Path.Direction.CW)
        }
        base.path(fill(0xa5dcefff.toInt()),stars)
        for(layer in 0..1){
            val buildings=Path();val windows=Path();val edges=Path()
            val period=W*(if(layer==0)1.34f else 1.12f)
            val count=if(layer==0)28 else 16
            val step=period/count
            for(i in 0 until count){
                val top=if(layer==0)545+rng.nextFloat()*260 else 720+rng.nextFloat()*255
                val w=step*(.72f+.27f*rng.nextFloat())
                val start=i*step
                for(x in floatArrayOf(start-period,start)){
                    buildings.addRect(x,top,x+w,H,Path.Direction.CW)
                    edges.addRect(x,top,x+3f,H,Path.Direction.CW)
                    if(i%4==1){
                        buildings.addRect(x+w*.22f,top-35,x+w*.78f,top,Path.Direction.CW)
                        buildings.addRect(x+w*.46f,top-103,x+w*.54f,top,Path.Direction.CW)
                        edges.addRect(x+w*.46f,top-104,x+w*.54f,top-99,Path.Direction.CW)
                    }
                }
                for(row in 0 until 20)for(col in 0 until 4){
                    if(rng.nextFloat()>.27f)continue
                    val y=top+12f+row*18f
                    for(x in floatArrayOf(start-period,start)){
                        val left=x+8+col*(w-12)/4
                        windows.addRect(left,y,left+w*.09f,y+6f,Path.Direction.CW)
                    }
                }
            }
            val b=bands[layer]
            b.path(fill(if(layer==0)0xff13233a.toInt() else 0xff060d18.toInt()),buildings)
            b.path(fill(accent.tint(if(layer==0)60 else 86)),edges)
            b.path(fill(accent.tint(if(layer==0)120 else 210)),windows)
        }
        front.rect(gradient(0f,0f,0f,H,0x7f000009,0x00000000,0x00000000,0xe6000206.toInt()))
    }
    private fun transit(){
        base.rect(gradient(0f,0f,W,H,0xff060c15.toInt(),0xff11202b.toInt(),0xff030608.toInt()))
        val grid=Path()
        for(i in 0..24){
            grid.moveTo(0f,i*50f);grid.lineTo(W,i*50f)
            grid.moveTo(i*50f,0f);grid.lineTo(i*50f,H)
        }
        base.path(fill(0x13c0efff).apply{style=Paint.Style.STROKE;strokeWidth=1.2f},grid)
        val lines=arrayOf(
            intArrayOf(-60,840,220,840,590,470,870,470,1260,80),
            intArrayOf(130,-60,130,290,590,750,810,750,1260,1200),
            intArrayOf(-60,260,310,260,690,640,1260,640),
            intArrayOf(1040,-60,1040,300,760,580,760,910,410,1260)
        )
        val colors=intArrayOf(accent,0xfffb9f5e.toInt(),0xff829aff.toInt(),0xff54ecb2.toInt())
        for((i,line) in lines.withIndex()){
            val path=Path()
            path.moveTo(line[0].toFloat(),line[1].toFloat())
            for(j in 2 until line.size step 2)path.lineTo(line[j].toFloat(),line[j+1].toFloat())
            base.path(fill(colors[i].tint(if(i==0)182 else 108)).apply{
                style=Paint.Style.STROKE;strokeWidth=if(i==0)13f else 8f;strokeJoin=Paint.Join.ROUND
            },path)
            val track=PathMeasure(path,false);routes.add(track)
            val circles=Path()
            for(j in 1..10){
                track.getPosTan(track.length*j/11,point,null)
                circles.addOval(point[0]-10,point[1]-10*ratio,point[0]+10,point[1]+10*ratio,Path.Direction.CW)
            }
            base.path(fill(0xff0b1420.toInt()),circles)
            base.path(fill(colors[i].tint(214)).apply{style=Paint.Style.STROKE;strokeWidth=3.8f},circles)
        }
        front.rect(gradient(0f,0f,0f,H,0xcd02060b.toInt(),0x3002060b,0x1802060b,0x9902060b.toInt()))
    }
    private fun prism(){
        base.rect(gradient(0f,H,W,0f,0xff050910.toInt(),0xff182436.toInt(),0xff050709.toInt()))
        val points=arrayOf(0f to -180f,640f to -180f,1350f to 45f,1350f to 350f,1350f to 740f,
            1320f to 1270f,850f to 1270f,480f to 1270f,-90f to 1220f,-90f to 980f,-90f to 530f,-90f to 265f,0f to -180f)
        val values=intArrayOf(22,74,13,169,48,122,20,76,145,32,87,11)
        for(i in values.indices){
            val a=points[i];val b=points[i+1]
            base.path(gradient(770f,558f,a.first,a.second,accent.tint(values[i]),accent.tint(2)),Path().apply{
                moveTo(770f,558f);lineTo(a.first,a.second);lineTo(b.first,b.second);close()
            })
        }
        front.rect(gradient(0f,0f,0f,H,0xbc01040a.toInt(),0x0901040a,0x9801040a.toInt()))
    }
    private fun mosaic(){
        base.rect(fill(0xff030508.toInt()))
        val rng=java.util.Random(18)
        val size=if(ratio>1.25f)100f else 150f
        var y=-size*ratio*.5f
        while(y<H){
            var x=-size*.4f
            while(x<W){
                val w=if(rng.nextFloat()>.68f)2*size else size
                val alpha=18+rng.nextInt(110)
                val hue=if(rng.nextInt(4)==0)0xff91b3e4.toInt() else accent
                base.path(gradient(x,y,x+w,y+size*ratio,hue.tint(alpha),hue.tint(alpha/3)),Path().apply{
                    addRect(x,y,x+w-6,y+(size-6)*ratio,Path.Direction.CW)
                })
                x+=w
            }
            y+=size*ratio
        }
        front.rect(gradient(0f,0f,W,H,0xd301040a.toInt(),0x3201040a,0x9c01040a.toInt()))
    }
    // Cache a single repeating period of each moving plate. The dense translucent
    // paths are composited once on a worker. Trim transparent rows, keep the
    // destination pixel density on phones and bound memory on very large screens.
    private class Strip(val top:Float,val bottom:Float,val paint:Paint)
    private class Prepared(val sky:Bitmap,val strips:List<Strip>)
    private val smooth=Paint(Paint.FILTER_BITMAP_FLAG)
    private val screen=RectF(0f,0f,W,H)
    @Volatile private var prepared:Prepared?=null
    @Volatile private var still:Bitmap?=null
    internal val frozen get()=still!=null
    internal fun prepare(width:Int,height:Int,freeze:Boolean){
        if(freeze){
            // One composition per window. The Fold inner display fits at 1:1.
            val factor=min(1.0,sqrt(5_000_000.0/(width.toDouble()*height)))
            val result=Bitmap.createBitmap((width*factor).roundToInt().coerceIn(1,4096),
                (height*factor).roundToInt().coerceIn(1,4096),Bitmap.Config.ARGB_8888)
            val canvas=Canvas(result)
            canvas.scale(result.width/W,result.height/H)
            paint(canvas,0)
            result.setHasAlpha(false)
            result.prepareToDraw()
            still=result
            return
        }
        if(!look.fluent || look.backdrop>=2 || look.strength==0 || look.opacity==0)return
        // There are no lines or shapes in this layer, only broad glows.
        val fadeScale=min(1.0,sqrt(1_250_000.0/(width.toDouble()*height)))
        val sky=Bitmap.createBitmap((width*fadeScale).roundToInt().coerceIn(1,4096),
            (height*fadeScale).roundToInt().coerceIn(1,4096),Bitmap.Config.ARGB_8888)
        val plane=Canvas(sky)
        plane.scale(sky.width/W,sky.height/H)
        base.draw(plane)
        sky.setHasAlpha(false)
        sky.prepareToDraw()
        val pixels=bands.mapIndexed{i,plate->
            val a=plate.verticalRange()
            width.toDouble()*height*(if(i==0)1.34 else 1.12)*(min(H,a.bottom+10f)-max(0f,a.top-10f))/H
        }.sum()
        val scale=min(1.0,sqrt(7_500_000.0/pixels)).toFloat()
        val strips=bands.mapIndexed{i,plate->
            val period=W*(if(i==0)1.34f else 1.12f)
            val area=plate.verticalRange()
            val top=max(0f,area.top-10f)
            val bottom=min(H,area.bottom+10f)
            val w=(width*scale*period/W).roundToInt().coerceIn(1,4096)
            val h=(height*scale*(bottom-top)/H).roundToInt().coerceIn(1,4096)
            val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(image)
            canvas.scale(w/period,h/(bottom-top));canvas.translate(0f,-top)
            plate.draw(canvas)
            image.prepareToDraw()
            val brush=Paint(Paint.FILTER_BITMAP_FLAG)
            brush.shader=BitmapShader(image,Shader.TileMode.REPEAT,Shader.TileMode.CLAMP).apply{
                setLocalMatrix(Matrix().apply{setScale(period/w,(bottom-top)/h);postTranslate(0f,top)})
            }
            Strip(top,bottom,brush)
        }
        prepared=Prepared(sky,strips)
    }
    fun paint(c:Canvas,ms:Long,waiting:Boolean=false){
        still?.let{c.drawBitmap(it,null,screen,smooth);return}
        if(waiting && (!look.animated || look.reduced)){
            c.drawColor(0xff0e1b34.toInt());return
        }
        val cache=prepared
        if(cache==null)base.draw(c) else c.drawBitmap(cache.sky,null,screen,smooth)
        if(look.fluent && look.backdrop<2 || !look.fluent && look.metroArt==1){
            for(i in 0..1){
                val period=if(i==0)28000.0 else 42000.0
                val speed=if(look.fluent)look.speed else look.citySpeed
                val phase=ms*speed/(100*period)%1.0
                val dx=(W*(if(i==0)1.34 else 1.12)*phase).toFloat()
                c.save();c.translate(dx,0f)
                val strip=cache?.strips?.get(i)
                if(strip!=null)c.drawRect(-dx,strip.top,W-dx,strip.bottom,strip.paint)
                else if(!waiting)bands[i].draw(c)
                c.restore()
            }
        }
        for(i in routes.indices){
            val route=routes[i]
            val t=((ms*look.citySpeed/(100.0*(14000+i*7000))+i*.23+.14)%1).toFloat()
            route.getPosTan(route.length*t,point,null)
            c.save();c.translate(point[0],point[1]);c.scale(1f,ratio)
            beacon.color=0x4affffff;c.drawCircle(0f,0f,26f,beacon)
            beacon.color=Color.WHITE;c.drawCircle(0f,0f,11f,beacon)
            c.restore()
        }
        front.draw(c)
    }
}

internal class Ribbon(private val look:Metro):Drawable(){
    @Volatile private var art:Wallpaper?=null
    private var outgoing:Drawable?=null
    private var fadeStart=-1L
    internal val transitioning get()=outgoing!=null
    internal fun transitionFrom(previous:Drawable?){
        if(look.reduced || previous==null || previous===this)return
        if(previous is Ribbon){
            // Preserve the last painted scene before stopping its animation.
            // The running setter discards the old transition.
            val visible=if(previous.preparing)previous.outgoing else null
            previous.running=false
            previous.outgoing=null
            if(visible!=null){
                outgoing=visible
                return
            }
        }
        outgoing=previous
    }
    private var pending=false
    private val tick=Runnable{pending=false;invalidateSelf()}
    private companion object {
        val painter=java.util.concurrent.Executors.newSingleThreadExecutor{r->Thread(r,"Fluent layers").apply{isDaemon=true}}
    }
    @Volatile private var preparing=false
    internal val frozen get()=art?.frozen==true
    private val freeze=look.fluent && (!look.animated || look.reduced)
    internal fun warm(){
        if(bounds.isEmpty)return
        val scene=Wallpaper(look,bounds.width().toFloat()/bounds.height())
        scene.prepare(bounds.width(),bounds.height(),freeze)
        art=scene
    }
    private var last=0L
    internal var elapsed=0L
    var running=true
        set(value){
            if(value==field)return
            field=value;unscheduleSelf(tick);pending=false;last=0L
            if(value)invalidateSelf() else outgoing=null
        }
    // Render a small, diffused copy once per wallpaper and size. The moving
    // scene remains visible through this layer. Never capture screen pixels.
    internal var frost:Bitmap?=null
        private set
    private fun diffuse(width:Int,height:Int):Bitmap{
        val scale=240f/max(width,height)
        val w=max(1,(width*scale).roundToInt())
        val h=max(1,(height*scale).roundToInt())
        val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val plane=Canvas(image)
        plane.scale(w/W,h/H)
        Wallpaper(look,width.toFloat()/height).paint(plane,0)
        val a=IntArray(w*h)
        val b=IntArray(a.size)
        image.getPixels(a,0,w,0,0,w,h)
        fun blur(input:IntArray,output:IntArray,columns:Int,rows:Int){
            for(y in 0 until rows){
                var red=0;var green=0;var blue=0
                for(x in -4 until columns){
                    val next=input[y*columns+(x+4).coerceAtMost(columns-1)]
                    red+=Color.red(next);green+=Color.green(next);blue+=Color.blue(next)
                    if(x<0)continue
                    if(x==0){
                        val edge=input[y*columns]
                        red+=4*Color.red(edge);green+=4*Color.green(edge);blue+=4*Color.blue(edge)
                    }
                    output[x*rows+y]=Color.rgb(red/9,green/9,blue/9)
                    val old=input[y*columns+max(0,x-4)]
                    red-=Color.red(old);green-=Color.green(old);blue-=Color.blue(old)
                }
            }
        }
        repeat(2){blur(a,b,w,h);blur(b,a,h,w)}
        image.setPixels(a,0,w,0,0,w,h)
        image.prepareToDraw()
        return image
    }
    private fun refreshGlass(v:View){
        if(v.background!=null)v.invalidate()
        if(v is android.view.ViewGroup)for(i in 0 until v.childCount)refreshGlass(v.getChildAt(i))
    }
    override fun onBoundsChange(b:Rect){art=null;frost=null;preparing=false}
    override fun draw(c:Canvas){
        if(bounds.isEmpty)return
        val host=callback as? View
        val moving=running && !preparing && (transitioning || (!freeze && look.animated)) && !look.reduced && isVisible &&
            host!=null && host.isShown && host.windowVisibility==View.VISIBLE
        if(moving && !pending){
            val now=SystemClock.uptimeMillis()
            if(last!=0L && !freeze && look.animated)elapsed+=(now-last).coerceIn(0,300)
            last=now;pending=true;scheduleSelf(tick,now+if(transitioning)16 else 30)
        }else if(!moving && pending){
            pending=false;last=0;unscheduleSelf(tick)
        }
        val w=bounds.width().toFloat();val h=bounds.height().toFloat()
        val scene=art?:Wallpaper(look,w/h).also{next->
            art=next
            if(host!=null && !host.context.prefs().getBoolean("contrast",false)){
                painter.execute{
                    if(art===next && callback===host){
                        val frame=runCatching{diffuse(w.toInt(),h.toInt())}.getOrNull()
                        host.post{if(art===next && host.background===this && frame!=null){
                            frost=frame;refreshGlass(host)
                        }}
                    }
                }
            }
            if(host!=null && look.fluent){
                preparing=true
                painter.execute{
                    if(art===next && callback===host){
                        try{next.prepare(w.toInt(),h.toInt(),freeze)}
                        catch(_:OutOfMemoryError){ /* retain direct vector drawing */ }
                        catch(_:IllegalArgumentException){ /* dimensions unsupported by the device */ }
                        finally{host.post{if(art===next){preparing=false;invalidateSelf()}}}
                    }
                }
            }
        }
        var layer=-1
        val previous=outgoing
        if(previous!=null){
            if(preparing){
                previous.bounds=bounds
                previous.draw(c)
                return
            }
            val now=SystemClock.uptimeMillis()
            if(fadeStart<0)fadeStart=now
            val t=((now-fadeStart)/(if(look.fluent)405f else 325f)).coerceIn(0f,1f)
            if(t>=1f || !running || look.reduced)outgoing=null
            else{
                previous.bounds=bounds
                previous.draw(c)
                if(!pending){pending=true;scheduleSelf(tick,now+16)}
                val alpha=(255*t*t*(3f-2f*t)).roundToInt()
                if(alpha==0)return
                layer=c.saveLayerAlpha(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),bounds.bottom.toFloat(),alpha)
            }
        }
        c.save();c.clipRect(bounds);c.translate(bounds.left.toFloat(),bounds.top.toFloat())
        c.scale(w/W,h/H);scene.paint(c,elapsed,preparing);c.restore()
        if(layer>=0)c.restoreToCount(layer)
    }
    override fun setAlpha(alpha:Int){}
    override fun setColorFilter(filter:ColorFilter?){}
    @Deprecated("legacy") override fun getOpacity()=PixelFormat.OPAQUE
}
