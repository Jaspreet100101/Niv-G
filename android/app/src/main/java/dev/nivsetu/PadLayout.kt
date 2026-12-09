package dev.nivsetu

import kotlin.math.*

// All preset geometry is independent of Android rendering and transport.
enum class LayoutPreset(val title: String, val description: String) {
    UNIVERSAL("Universal · four fingers", "Large shoulder controls, all standard gamepad inputs"),
    THUMB("Two thumbs · radial", "Shoulder controls around the natural thumb positions"),
    RACING("Racing", "Large pedals and steering stick"),
    FIGHTING("Fighting", "Large D-pad and six action buttons"),
    SHOOTER("Shooter", "Large aim/fire and camera control area"),
    CLASSIC("Classic · original", "Original compact layout")
}
enum class TriggerMode(val title: String) { DIGITAL("Digital · hold for 100%"), ANALOG("Analog · slide to adjust"), TOGGLE("Toggle · tap on/off") }
enum class Shape { BOX, CIRCLE, ARC }
data class Control(val id: String, val label: String, val x: Float, val y: Float, val w: Float, val h: Float,
                   val bit: Int = -1, val shape: Shape = Shape.BOX, val start: Float = 0f, val sweep: Float = 0f,
                   val inner: Float = 0f) {
    fun hit(px: Float, py: Float, extra: Float = 0f): Boolean {
        val dx = px-x; val dy = py-y
        return when(shape) {
            Shape.BOX -> abs(dx) <= w/2+extra && abs(dy) <= h/2+extra
            Shape.CIRCLE -> hypot(dx,dy) <= w/2+extra
            Shape.ARC -> {
                val radius=hypot(dx,dy); val a=((Math.toDegrees(atan2(dy,dx).toDouble()).toFloat()-start)%360+360)%360
                radius >= inner-extra && radius <= w/2+extra && a <= sweep
            }
        }
    }
}
object PadLayouts {
    const val WIDTH=840f; const val HEIGHT=386f
    private fun b(id:String,x:Float,y:Float,w:Float,h:Float,bit:Int=-1,label:String=id,shape:Shape=Shape.BOX)=Control(id,label,x,y,w,h,bit,shape)
    private fun face(id:String,x:Float,y:Float,r:Float,bit:Int)=b(id,x,y,r*2,r*2,bit,id,Shape.CIRCLE)
    private fun stick(id:String,x:Float,y:Float,r:Float)=b(id,x,y,r*2,r*2,shape=Shape.CIRCLE)
    private fun shoulders()=listOf(b("LT",101f,58.5f,165f,83f),b("LB",247.5f,58.5f,103f,83f,4),b("RB",592.5f,58.5f,103f,83f,5),b("RT",738.5f,58.5f,165f,83f))
    private fun middle(y:Float=137f)=listOf(b("BACK",333f,y,65f,37f,6,"−"),b("HOME",416f,y,65f,37f,10),b("START",499f,y,65f,37f,7,"+"))
    private fun faces(x:Float,y:Float,r:Float=35f,step:Float=62f)=listOf(face("Y",x,y-step,r,3),face("X",x-step,y,r,2),face("B",x+step,y,r,1),face("A",x,y+step,r,0))
    private fun arc(id:String,x:Float,y:Float,start:Float,bit:Int=-1)=Control(id,id,x,y,272f,272f,bit,Shape.ARC,start,45f,87f)
    fun controls(p:LayoutPreset):List<Control> = when(p){
        LayoutPreset.UNIVERSAL -> shoulders()+middle()+listOf(
            // My comfort layout (saved as the default; "Reset layout" returns to this)
            stick("L",98f,251f,60f),stick("R",528f,267f,67.5f),
            b("D",300f,265f,147f,147f),
            b("L3",299.5f,368f,62f,33f,8),b("R3",531f,365f,62f,29f,9),
            face("Y",773f,209f,38.5f,3),face("X",715f,271f,38.5f,2),
            face("B",801f,287f,38.5f,1),face("A",742f,347f,38.5f,0))
        LayoutPreset.THUMB -> listOf(arc("LT",165f,194f,205f),arc("LB",165f,194f,270f,4),arc("RB",675f,194f,225f,5),arc("RT",675f,194f,290f),stick("L",165f,194f,77f),stick("R",455f,282f,56f),b("D",330f,275f,104f,104f),b("L3",165f,316f,70f,40f,8),b("R3",455f,359f,70f,40f,9))+middle(129f)+faces(675f,194f,28f,54f)
        LayoutPreset.RACING -> listOf(stick("L",160f,230f,122f),b("LT",595f,253f,125f,190f,label="BRAKE · LT"),b("RT",748f,229f,146f,244f,label="GAS · RT"),b("LB",96f,49f,142f,64f,4),b("RB",744f,49f,142f,64f,5),b("D",345f,265f,104f,104f),b("L3",160f,372f,66f,26f,8),b("R3",493f,358f,57f,34f,9),stick("R",467f,284f,38f),face("A",445f,190f,25f,0),face("B",505f,190f,25f,1),face("X",365f,165f,25f,2),face("Y",445f,126f,25f,3))+listOf(b("BACK",298f,115f,57f,34f,6,"−"),b("START",555f,115f,57f,34f,7,"+"),b("HOME",332f,358f,70f,34f,10))
        LayoutPreset.FIGHTING -> shoulders()+middle()+listOf(b("D",154f,233f,216f,216f),face("X",570f,206f,39f,2),face("Y",660f,206f,39f,3),face("RB2",750f,206f,39f,5).copy(label="RB"),face("A",570f,302f,39f,0),face("B",660f,302f,39f,1),face("LB2",750f,302f,39f,4).copy(label="LB"),stick("L",330f,286f,49f),stick("R",445f,286f,49f),b("L3",330f,356f,60f,35f,8),b("R3",445f,356f,60f,35f,9))
        LayoutPreset.SHOOTER -> listOf(b("LT",113f,63f,180f,86f,label="AIM · LT"),b("RT",727f,63f,180f,86f,label="FIRE · RT"),b("LB",260f,63f,88f,76f,4),b("RB",580f,63f,88f,76f,5),stick("L",144f,236f,101f),b("R",606f,250f,222f,194f,label="LOOK"),b("D",345f,280f,104f,104f),b("L3",144f,357f,75f,34f,8),b("R3",606f,367f,72f,30f,9),face("Y",753f,145f,29f,3),face("X",753f,213f,29f,2),face("B",753f,281f,29f,1),face("A",753f,349f,29f,0))+middle(129f)
        LayoutPreset.CLASSIC -> listOf(b("LT",92f,16f,143f,24f),b("RT",748f,16f,143f,24f),b("LB",92f,50f,143f,35f,4),b("RB",748f,50f,143f,35f,5),stick("L",118f,197f,71f),stick("R",546f,249f,71f),b("D",286f,277f,116f,116f),b("L3",105f,340f,59f,29f,8),b("R3",546f,340f,59f,29f,9))+faces(727f,176f,30f,68f)+middle(129f)
    }
}











//package dev.nivsetu
//
//import kotlin.math.*
//
//// All preset geometry is independent of Android rendering and transport.
//enum class LayoutPreset(val title: String, val description: String) {
//    UNIVERSAL("Universal · four fingers", "Large shoulder controls, all standard gamepad inputs"),
//    THUMB("Two thumbs · radial", "Shoulder controls around the natural thumb positions"),
//    RACING("Racing", "Large pedals and steering stick"),
//    FIGHTING("Fighting", "Large D-pad and six action buttons"),
//    SHOOTER("Shooter", "Large aim/fire and camera control area"),
//    CLASSIC("Classic · original", "Original compact layout")
//}
//enum class TriggerMode(val title: String) { DIGITAL("Digital · hold for 100%"), ANALOG("Analog · slide to adjust"), TOGGLE("Toggle · tap on/off") }
//enum class Shape { BOX, CIRCLE, ARC }
//data class Control(val id: String, val label: String, val x: Float, val y: Float, val w: Float, val h: Float,
//                   val bit: Int = -1, val shape: Shape = Shape.BOX, val start: Float = 0f, val sweep: Float = 0f,
//                   val inner: Float = 0f) {
//    fun hit(px: Float, py: Float, extra: Float = 0f): Boolean {
//        val dx = px-x; val dy = py-y
//        return when(shape) {
//            Shape.BOX -> abs(dx) <= w/2+extra && abs(dy) <= h/2+extra
//            Shape.CIRCLE -> hypot(dx,dy) <= w/2+extra
//            Shape.ARC -> {
//                val radius=hypot(dx,dy); val a=((Math.toDegrees(atan2(dy,dx).toDouble()).toFloat()-start)%360+360)%360
//                radius >= inner-extra && radius <= w/2+extra && a <= sweep
//            }
//        }
//    }
//}
//object PadLayouts {
//    const val WIDTH=840f; const val HEIGHT=386f
//    private fun b(id:String,x:Float,y:Float,w:Float,h:Float,bit:Int=-1,label:String=id,shape:Shape=Shape.BOX)=Control(id,label,x,y,w,h,bit,shape)
//    private fun face(id:String,x:Float,y:Float,r:Float,bit:Int)=b(id,x,y,r*2,r*2,bit,id,Shape.CIRCLE)
//    private fun stick(id:String,x:Float,y:Float,r:Float)=b(id,x,y,r*2,r*2,shape=Shape.CIRCLE)
//    private fun shoulders()=listOf(b("LT",101f,58.5f,165f,83f),b("LB",247.5f,58.5f,103f,83f,4),b("RB",592.5f,58.5f,103f,83f,5),b("RT",738.5f,58.5f,165f,83f))
//    private fun middle(y:Float=137f)=listOf(b("BACK",333f,y,65f,37f,6,"−"),b("HOME",416f,y,65f,37f,10),b("START",499f,y,65f,37f,7,"+"))
//    private fun faces(x:Float,y:Float,r:Float=35f,step:Float=62f)=listOf(face("Y",x,y-step,r,3),face("X",x-step,y,r,2),face("B",x+step,y,r,1),face("A",x,y+step,r,0))
//    private fun arc(id:String,x:Float,y:Float,start:Float,bit:Int=-1)=Control(id,id,x,y,272f,272f,bit,Shape.ARC,start,45f,87f)
//    fun controls(p:LayoutPreset):List<Control> = when(p){
//        LayoutPreset.UNIVERSAL -> shoulders()+middle()+listOf(stick("L",139f,226f,92f),stick("R",526f,264f,75f),b("D",338f,273f,134f,134f),b("L3",139f,349f,62f,33f,8),b("R3",526f,363f,62f,29f,9))+faces(723f,213f)
//        LayoutPreset.THUMB -> listOf(arc("LT",165f,194f,205f),arc("LB",165f,194f,270f,4),arc("RB",675f,194f,225f,5),arc("RT",675f,194f,290f),stick("L",165f,194f,77f),stick("R",455f,282f,56f),b("D",330f,275f,104f,104f),b("L3",165f,316f,70f,40f,8),b("R3",455f,359f,70f,40f,9))+middle(129f)+faces(675f,194f,28f,54f)
//        LayoutPreset.RACING -> listOf(stick("L",160f,230f,122f),b("LT",595f,253f,125f,190f,label="BRAKE · LT"),b("RT",748f,229f,146f,244f,label="GAS · RT"),b("LB",96f,49f,142f,64f,4),b("RB",744f,49f,142f,64f,5),b("D",345f,265f,104f,104f),b("L3",160f,372f,66f,26f,8),b("R3",493f,358f,57f,34f,9),stick("R",467f,284f,38f),face("A",445f,190f,25f,0),face("B",505f,190f,25f,1),face("X",365f,165f,25f,2),face("Y",445f,126f,25f,3))+listOf(b("BACK",298f,115f,57f,34f,6,"−"),b("START",555f,115f,57f,34f,7,"+"),b("HOME",332f,358f,70f,34f,10))
//        LayoutPreset.FIGHTING -> shoulders()+middle()+listOf(b("D",154f,233f,216f,216f),face("X",570f,206f,39f,2),face("Y",660f,206f,39f,3),face("RB2",750f,206f,39f,5).copy(label="RB"),face("A",570f,302f,39f,0),face("B",660f,302f,39f,1),face("LB2",750f,302f,39f,4).copy(label="LB"),stick("L",330f,286f,49f),stick("R",445f,286f,49f),b("L3",330f,356f,60f,35f,8),b("R3",445f,356f,60f,35f,9))
//        LayoutPreset.SHOOTER -> listOf(b("LT",113f,63f,180f,86f,label="AIM · LT"),b("RT",727f,63f,180f,86f,label="FIRE · RT"),b("LB",260f,63f,88f,76f,4),b("RB",580f,63f,88f,76f,5),stick("L",144f,236f,101f),b("R",606f,250f,222f,194f,label="LOOK"),b("D",345f,280f,104f,104f),b("L3",144f,357f,75f,34f,8),b("R3",606f,367f,72f,30f,9),face("Y",753f,145f,29f,3),face("X",753f,213f,29f,2),face("B",753f,281f,29f,1),face("A",753f,349f,29f,0))+middle(129f)
//        LayoutPreset.CLASSIC -> listOf(b("LT",92f,16f,143f,24f),b("RT",748f,16f,143f,24f),b("LB",92f,50f,143f,35f,4),b("RB",748f,50f,143f,35f,5),stick("L",118f,197f,71f),stick("R",546f,249f,71f),b("D",286f,277f,116f,116f),b("L3",105f,340f,59f,29f,8),b("R3",546f,340f,59f,29f,9))+faces(727f,176f,30f,68f)+middle(129f)
//    }
//}
