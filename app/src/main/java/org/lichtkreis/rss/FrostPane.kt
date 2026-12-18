package org.lichtkreis.rss

import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.FrameLayout

// Keep the original display list crisp. Replay only the narrow strip behind
// the floating dock at half resolution. No software readback or bitmap churn.
@android.annotation.TargetApi(31)
internal class FrostPane(context:Context):FrameLayout(context){
    private val d=resources.displayMetrics.density
    private val clip=Path()
    private val node=RenderNode("Zwielicht dock").apply{
        val radius=7f*d
        setRenderEffect(RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP))
    }
    override fun drawChild(canvas:Canvas,child:View,time:Long):Boolean{
        val result=super.drawChild(canvas,child,time)
        if(childCount!=2 || child!==getChildAt(0) || !canvas.isHardwareAccelerated)return result
        val dock=getChildAt(1)
        if(dock.visibility!=VISIBLE || dock.height==0 || width<2 || height<2)return result
        val y=(dock.top-(22*d).toInt()).coerceAtLeast(0)
        val h=(height-y+1)/2
        if(h<1)return result
        node.setPosition(0,0,(width+1)/2,h)
        val recording=node.beginRecording()
        try{
            recording.scale(.5f,.5f)
            recording.translate(0f,-y.toFloat())
            super.drawChild(recording,child,time)
        }finally{node.endRecording()}
        val checkpoint=canvas.save()
        clip.rewind()
        clip.addRoundRect(dock.left.toFloat(),dock.top.toFloat(),dock.right.toFloat(),dock.bottom.toFloat(),
            19*d,19*d,Path.Direction.CW)
        canvas.clipPath(clip)
        canvas.translate(0f,y.toFloat())
        canvas.scale(2f,2f)
        canvas.drawRenderNode(node)
        canvas.restoreToCount(checkpoint)
        return result
    }
    override fun onDetachedFromWindow(){
        node.discardDisplayList()
        super.onDetachedFromWindow()
    }
}
