package dev.nivsetu

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class PadView(context:Context, private val output:(PadState)->Unit,private val menu:()->Unit,private val settings:()->Unit):View(context){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface=Typeface.create("sans-serif-medium",0) }
    private val bg=Color.rgb(24,19,16);private val panel=Color.rgb(46,36,30);private val line=Color.rgb(105,85,70);private val ink=Color.rgb(255,224,201);private val gold=Color.rgb(255,192,109);private val muted=Color.rgb(202,181,168)
    private val triggerBg=Color.rgb(69,51,39)
    private val prefs=context.getSharedPreferences("settings",Context.MODE_PRIVATE)
    var haptics=prefs.getBoolean("haptics",true);var floating=prefs.getBoolean("floating",true)
    var glide=prefs.getBoolean("glide",true)
    var volumeMapping=prefs.getBoolean("volume_mapping",false)
    var triggerMode=TriggerMode.values().firstOrNull{it.name==prefs.getString("trigger_mode","")}?:TriggerMode.DIGITAL
    var preset=LayoutPreset.values().firstOrNull{it.name==prefs.getString("layout","")}?:LayoutPreset.UNIVERSAL
        private set
    var connection="LOCAL TEST"
    private data class Touch(val id:Int,var control:Control,var x:Float,var y:Float,val ox:Float,val oy:Float)
    private val touches=linkedMapOf<Int,Touch>()
    private val heldVolume=mutableSetOf<String>()
    private val latched=mutableSetOf<String>()
    private var state=PadState.NEUTRAL
    private var scale=1f;private var logicalW=PadLayouts.WIDTH;private var logicalH=PadLayouts.HEIGHT
    private var controls=emptyList<Control>()
    private var connect=Control("CONNECT","CONNECT",365f,74f,102f,38f)
    private var gear=Control("SETTINGS","SETTINGS",475f,74f,102f,38f)
    private var editing=false
    private var selected:String?=null
    private var editorPointer=-1
    private var editorLastX=0f;private var editorLastY=0f
    private var draft=mutableMapOf<String,Control>()
    private var editorAlpha=100
    private var editorBarTop=true
    private var opacity=prefs.getInt("opacity",100).coerceIn(35,100)
    private fun key(id:String,field:String)="layout_${preset.name}_${id}_$field"
    private fun rect(x:Float,y:Float,w:Float,h:Float)=RectF(x-w/2,y-h/2,x+w/2,y+h/2)
    private fun rect(a:Control)=rect(a.x,a.y,a.w,a.h)
    private fun place(a:Control):Control{
        val cx=a.x*logicalW/PadLayouts.WIDTH;val cy=a.y*logicalH/PadLayouts.HEIGHT
        return a.copy(x=cx,y=cy)
    }
    private fun restoreControls():List<Control> = PadLayouts.controls(preset).map { a ->
        val base=place(a);val size=prefs.getFloat(key(a.id,"size"),1f).coerceIn(.65f,1.6f)
        val x=prefs.getFloat(key(a.id,"x"),base.x/logicalW)*logicalW
        val y=prefs.getFloat(key(a.id,"y"),base.y/logicalH)*logicalH
        fit(base.copy(x=x,y=y,w=base.w*size,h=base.h*size,inner=base.inner*size))
    }
    private fun fit(a:Control):Control{
        // Arc centres may coincide with sticks; keep their full outer radius visible.
        val hx=min(a.w/2,logicalW/2);val hy=min(a.h/2,logicalH/2)
        return a.copy(x=a.x.coerceIn(hx,logicalW-hx),y=a.y.coerceIn(hy,logicalH-hy))
    }
    private fun rebuild(){controls=restoreControls();connect=place(Control("CONNECT","CONNECT",365f,74f,102f,38f));gear=place(Control("SETTINGS","SETTINGS",475f,74f,102f,38f));invalidate()}
    fun selectPreset(value:LayoutPreset){reset();editing=false;preset=value;prefs.edit().putString("layout",value.name).apply();rebuild()}
    fun saveSettings(){reset();prefs.edit().putBoolean("haptics",haptics).putBoolean("floating",floating).putBoolean("glide",glide).putBoolean("volume_mapping",volumeMapping).putString("trigger_mode",triggerMode.name).apply();invalidate()}
    fun resetLayout(){reset();val e=prefs.edit();for(a in PadLayouts.controls(preset))for(f in listOf("x","y","size"))e.remove(key(a.id,f));e.apply();rebuild()}
    fun beginEditor(){reset();draft=controls.associateBy{it.id}.toMutableMap();editorAlpha=opacity;editorBarTop=true;selected=null;editorPointer=-1;editing=true;invalidate()}
    fun isEditing()=editing
    fun endEditor(save:Boolean){if(!editing)return; if(save){val e=prefs.edit();for(a in draft.values){val base=PadLayouts.controls(preset).first{it.id==a.id};e.putFloat(key(a.id,"x"),a.x/logicalW).putFloat(key(a.id,"y"),a.y/logicalH).putFloat(key(a.id,"size"),a.w/base.w)};opacity=editorAlpha;e.putInt("opacity",opacity).apply()};editing=false;editorPointer=-1;draft.clear();reset();rebuild()}
    private fun editorButtons()=listOf("CANCEL","− SIZE","+ SIZE","OPACITY","MOVE BAR","SAVE").mapIndexed{i,name->Control(name,name,logicalW/2+(i-2.5f)*91f,if(editorBarTop)22f else logicalH-22f,86f,40f)}
    // Editor toolbar can move between the top and bottom edges; no game input is emitted while editing.
    private fun box(c:Canvas,r:RectF,radius:Float,fill:Int,stroke:Int=line){p.style=Paint.Style.FILL;p.color=fill;c.drawRoundRect(r,radius,radius,p);p.style=Paint.Style.STROKE;p.strokeWidth=1.8f;p.color=stroke;c.drawRoundRect(r,radius,radius,p);p.style=Paint.Style.FILL}
    private fun circle(c:Canvas,x:Float,y:Float,r:Float,fill:Int,stroke:Int=line){p.style=Paint.Style.FILL;p.color=fill;c.drawCircle(x,y,r,p);p.style=Paint.Style.STROKE;p.strokeWidth=2f;p.color=stroke;c.drawCircle(x,y,r,p);p.style=Paint.Style.FILL}
    private fun label(c:Canvas,s:String,x:Float,y:Float,size:Float=20f,color:Int=ink){p.color=color;p.textSize=size;p.textAlign=Paint.Align.CENTER;c.drawText(s,x,y-(p.ascent()+p.descent())/2,p)}
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){if(w<=0||h<=0)return; if(editing)endEditor(false);scale=min(w/PadLayouts.WIDTH,h/PadLayouts.HEIGHT);logicalW=w/scale;logicalH=h/scale;reset();rebuild()}
    override fun onDraw(c:Canvas){super.onDraw(c);c.drawColor(bg);c.save();c.scale(scale,scale)
        label(c,"N I V - S E T U",logicalW/2,24f,18f,gold);label(c,if(editing)"EDIT · tap or drag a control" else connection.take(48),logicalW/2,43f,11f,muted)
        val displayed:Collection<Control> = if(editing)draft.values else controls
        val alpha=(if(editing)editorAlpha else opacity)*255/100
        val layer=if(alpha<255)c.saveLayerAlpha(0f,0f,logicalW,logicalH,alpha) else -1
        for(a in displayed)drawControl(c,a)
        if(layer>=0)c.restoreToCount(layer)
        for(a in displayed){if(editing&&selected==a.id){p.style=Paint.Style.STROKE;p.color=gold;p.strokeWidth=2.5f;c.drawRoundRect(rect(a),9f,9f,p);p.style=Paint.Style.FILL}}
        if(editing){for(a in editorButtons()){box(c,rect(a),7f,bg,gold);label(c,a.label,a.x,a.y,12f,gold)}}else{
            for(a in listOf(connect,gear)){box(c,rect(a),9f,panel);label(c,a.label,a.x,a.y,13f)}
        }
        c.restore()
    }
    private fun arcPath(a:Control):Path {val outer=a.w/2;val inner=a.inner;return Path().apply{arcTo(rect(a.x,a.y,outer*2,outer*2),a.start,a.sweep,true);arcTo(rect(a.x,a.y,inner*2,inner*2),a.start+a.sweep,-a.sweep,false);close()}}
    private fun drawControl(c:Canvas,a:Control){
        when(a.id){"L","R"->{drawStick(c,a);return};"D"->{drawDpad(c,a);return}}
        val isTrigger=a.id=="LT"||a.id=="RT";val value=if(a.id=="LT")state.lt else if(a.id=="RT")state.rt else 0
        val active=if(isTrigger)value>0 else a.bit>=0&&state.buttons and (1 shl a.bit)!=0
        val fill=if(active)gold else if(isTrigger)triggerBg else panel
        val stroke=if(isTrigger)gold else line
        when(a.shape){Shape.BOX->box(c,rect(a),min(18f,a.h/4),if(isTrigger&&value in 1..254)triggerBg else fill,stroke);Shape.CIRCLE->circle(c,a.x,a.y,a.w/2,fill,stroke);Shape.ARC->{val path=arcPath(a);p.color=fill;c.drawPath(path,p);p.style=Paint.Style.STROKE;p.strokeWidth=1.8f;p.color=stroke;c.drawPath(path,p);p.style=Paint.Style.FILL}}
        if(isTrigger&&value in 1..254&&a.shape==Shape.BOX){val r=rect(a);p.color=gold;val progress=if(preset==LayoutPreset.RACING)RectF(r.left,r.bottom-r.height()*value/255f,r.right,r.bottom) else RectF(r.left,r.top,r.left+r.width()*value/255f,r.bottom);c.drawRoundRect(progress,min(10f,a.h/4),min(10f,a.h/4),p)}
        val angle=Math.toRadians((a.start+a.sweep/2).toDouble());val r=(a.inner+a.w/2)/2;val lx=if(a.shape==Shape.ARC)a.x+cos(angle).toFloat()*r else a.x;val ly=if(a.shape==Shape.ARC)a.y+sin(angle).toFloat()*r else a.y
        val size=when{a.shape==Shape.CIRCLE->min(27f,a.w*.39f);a.shape==Shape.ARC->19f;isTrigger->min(24f,a.h*.34f);else->min(24f,a.h*.45f)}
        val textColor=if(active&&(!isTrigger||value==255||a.shape==Shape.ARC))bg else when(a.id){"A"->Color.rgb(177,174,106);"B"->Color.rgb(241,143,131);"Y"->Color.rgb(234,196,108);else->ink}
        val suffix=if(isTrigger&&triggerMode==TriggerMode.TOGGLE&&a.id in latched)" •" else ""
        label(c,a.label+suffix,lx,ly-(if(isTrigger&&a.shape==Shape.BOX&&a.h>=64)8 else 0),size,textColor)
        if(isTrigger&&a.shape==Shape.BOX&&a.h>=64)label(c,if(value>0)"${value*100/255}%" else if(triggerMode==TriggerMode.TOGGLE)"TOGGLE" else "TRIGGER",lx,ly+20f,11f,if(value==255)bg else gold)
    }
    private fun drawStick(c:Canvas,a:Control){val t=touches.values.firstOrNull{it.control.id==a.id};val ax=if(a.id=="L")state.lx else state.rx;val ay=if(a.id=="L")state.ly else state.ry
        val x=t?.ox?:a.x;val y=t?.oy?:a.y;val r=min(a.w,a.h)/2
        if(a.shape==Shape.BOX){box(c,rect(a),18f,panel);label(c,a.label,a.x,a.y-r*.65f,16f,muted)}else{circle(c,x,y,r,panel);circle(c,x,y,r*.66f,bg)}
        val kx=x+ax/32767f*r*.65f;val ky=y+ay/32767f*r*.65f;circle(c,kx,ky,r*.36f,if(t==null)line else gold);label(c,a.id,kx,ky,min(20f,r*.3f),bg)
    }
    private fun drawDpad(c:Canvas,a:Control){val radius=min(a.w,a.h)/2;val step=radius*.67f;val w=radius*.66f;val active=listOf(state.hat in listOf(7,0,1),state.hat in 1..3,state.hat in 3..5,state.hat in 5..7)
        for(i in 0..3){val x=a.x+listOf(0f,step,0f,-step)[i];val y=a.y+listOf(-step,0f,step,0f)[i];box(c,rect(x,y,w,w),w*.16f,if(active[i])gold else panel);label(c,listOf("▲","▶","▼","◀")[i],x,y,w*.4f,if(active[i])bg else ink)};circle(c,a.x,a.y,w*.47f,panel)
    }
    private fun hit(x:Float,y:Float,list:Collection<Control> = controls):Control?{
        // Exact visible targets always win over expanded hitboxes. Buttons take priority over floating stick regions.
        val order=list.sortedBy{if(it.id=="L"||it.id=="R")1 else 0}
        return order.firstOrNull{it.hit(x,y)}?:order.filter{it.hit(x,y,if(it.id=="L"||it.id=="R")10f else 5f)}.minByOrNull{hypot(x-it.x,y-it.y)}
    }
    private fun pulse(){if(haptics)performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)}
    private fun down(id:Int,x:Float,y:Float){if(connect.hit(x,y,3f)){reset();menu();return};if(gear.hit(x,y,3f)){reset();settings();return}
        val a=hit(x,y)?:return
        if(a.id in listOf("L","R","D","LT","RT")&&touches.values.any{it.control.id==a.id})return
        if(a.id in listOf("LT","RT")&&triggerMode==TriggerMode.TOGGLE){if(!latched.add(a.id))latched.remove(a.id);pulse();return}
        val float=a.id in listOf("L","R")&&floating
        // Keep the floating origin within the screen, not inside another control.
        val ox=if(float)x else a.x;val oy=if(float)y else a.y
        touches[id]=Touch(id,a,x,y,ox,oy);pulse()
    }
    private fun axes(t:Touch?):Pair<Int,Int>{if(t==null)return 0 to 0;val r=min(t.control.w,t.control.h)*.325f;var x=(t.x-t.ox)/r;var y=(t.y-t.oy)/r;val len=hypot(x,y);if(len<.08f)return 0 to 0;val mag=((len-.08f)/.92f).coerceIn(0f,1f);x=x/len*mag;y=y/len*mag;return Protocol.axis(x) to Protocol.axis(y)}
    private fun hat(t:Touch?):Int{if(t==null)return 8;val x=t.x-t.control.x;val y=t.y-t.control.y;if(hypot(x,y)<min(t.control.w,t.control.h)*.12f)return 8;return ((atan2(x,-y)*4/PI).roundToInt()+8)%8}
    private fun tr(id:String):Int{if(id in heldVolume||id in latched)return 255;val t=touches.values.firstOrNull{it.control.id==id}?:return 0;if(triggerMode!=TriggerMode.ANALOG)return 255;val a=t.control
        return if(a.shape==Shape.ARC){val r=hypot(t.x-a.x,t.y-a.y);((r-a.inner)/(a.w/2-a.inner)*255).roundToInt().coerceIn(0,255)}else if(preset==LayoutPreset.RACING) ((a.y+a.h/2-t.y)/a.h*255).roundToInt().coerceIn(0,255) else ((t.x-(a.x-a.w/2))/a.w*255).roundToInt().coerceIn(0,255)}
    private fun emit(){if(editing)return;var bits=0;for(t in touches.values)if(t.control.bit>=0)bits=bits or (1 shl t.control.bit);val l=axes(touches.values.firstOrNull{it.control.id=="L"});val r=axes(touches.values.firstOrNull{it.control.id=="R"});val lt=tr("LT");val rt=tr("RT");if(lt>0)bits=bits or (1 shl 11);if(rt>0)bits=bits or (1 shl 12);val s=PadState(bits,hat(touches.values.firstOrNull{it.control.id=="D"}),l.first,l.second,r.first,r.second,lt,rt);if(s!=state){state=s;output(s)};postInvalidateOnAnimation()}
    fun volume(id:String,down:Boolean):Boolean{if(!volumeMapping||editing)return false;if(down)heldVolume.add(id)else heldVolume.remove(id);emit();return true}
    fun reset(){touches.clear();latched.clear();heldVolume.clear();state=PadState.NEUTRAL;output(state);invalidate()}
    private fun editTouch(e:MotionEvent):Boolean{val i=e.actionIndex;val x=e.getX(i)/scale;val y=e.getY(i)/scale
        when(e.actionMasked){MotionEvent.ACTION_DOWN->{val b=editorButtons().firstOrNull{it.hit(x,y)};if(b!=null){when(b.id){"CANCEL"->endEditor(false);"SAVE"->endEditor(true);"OPACITY"->{editorAlpha=if(editorAlpha<=40)100 else editorAlpha-15};"MOVE BAR"->{editorBarTop=!editorBarTop};"− SIZE","+ SIZE"->{val a=draft[selected];if(a!=null){val base=PadLayouts.controls(preset).first{it.id==a.id};val f=(a.w/base.w+(if(b.id=="+ SIZE").1f else -.1f)).coerceIn(.65f,1.6f);draft[a.id]=fit(a.copy(w=base.w*f,h=base.h*f,inner=base.inner*f))}}};invalidate();return true};selected=hit(x,y,draft.values)?.id;editorPointer=e.getPointerId(i);editorLastX=x;editorLastY=y};MotionEvent.ACTION_MOVE->{val ix=e.findPointerIndex(editorPointer);val a=draft[selected];if(ix>=0&&a!=null){val nx=e.getX(ix)/scale;val ny=e.getY(ix)/scale;draft[a.id]=fit(a.copy(x=a.x+nx-editorLastX,y=a.y+ny-editorLastY));editorLastX=nx;editorLastY=ny}};MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{editorPointer=-1}}
        invalidate();return true}
    override fun onTouchEvent(event:MotionEvent):Boolean{
        if(editing)return editTouch(event)
        fun x(i:Int)=event.getX(i)/scale
        fun y(i:Int)=event.getY(i)/scale
        when(event.actionMasked){MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN->{if(event.actionMasked==MotionEvent.ACTION_DOWN){parent?.requestDisallowInterceptTouchEvent(true);requestUnbufferedDispatch(event)};val i=event.actionIndex;down(event.getPointerId(i),x(i),y(i))};MotionEvent.ACTION_MOVE->{for(i in 0 until event.pointerCount){val t=touches[event.getPointerId(i)]?:continue;t.x=x(i);t.y=y(i);if(glide&&t.control.id in listOf("A","B","X","Y","LB2","RB2")){val b=controls.firstOrNull{it.id in listOf("A","B","X","Y","LB2","RB2")&&it.hit(t.x,t.y,-3f)};if(b!=null&&b.id!=t.control.id){t.control=b;pulse()}}}};MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP->touches.remove(event.getPointerId(event.actionIndex));MotionEvent.ACTION_CANCEL->{reset();return true}}
        emit();return true
    }
}
