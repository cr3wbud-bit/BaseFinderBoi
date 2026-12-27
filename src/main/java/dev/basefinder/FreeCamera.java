package dev.basefinder;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Camera position is independent of the player; arrow keys do not move the player. */
public final class FreeCamera {
    public static boolean active;
    public static Vec3 position = Vec3.ZERO;
    public static float yaw, pitch;
    private static Object level;
    public static void toggle(Minecraft mc) {
        if (active) { active=false; return; }
        if (mc.player==null || mc.level==null) return;
        position=mc.player.getEyePosition();
        yaw=mc.player.getYRot(); pitch=mc.player.getXRot();
        level=mc.level; active=true;
    }
    private static boolean key(long window,int key) { return GLFW.glfwGetKey(window,key)==GLFW.GLFW_PRESS; }
    public static void tick(Minecraft mc) {
        if (!active) return;
        if (mc.level!=level || mc.player==null) { active=false; return; }
        if (mc.gui.screen()!=null) return;
        long w=mc.getWindow().handle();
        if (key(w,GLFW.GLFW_KEY_J)) yaw-=4;
        if (key(w,GLFW.GLFW_KEY_L)) yaw+=4;
        if (key(w,GLFW.GLFW_KEY_I)) pitch=Math.max(-89,pitch-4);
        if (key(w,GLFW.GLFW_KEY_K)) pitch=Math.min(89,pitch+4);
        double speed=key(w,GLFW.GLFW_KEY_LEFT_SHIFT)?1.2:.45;
        double forward=(key(w,GLFW.GLFW_KEY_UP)?1:0)-(key(w,GLFW.GLFW_KEY_DOWN)?1:0);
        double side=(key(w,GLFW.GLFW_KEY_RIGHT)?1:0)-(key(w,GLFW.GLFW_KEY_LEFT)?1:0);
        double vertical=(key(w,GLFW.GLFW_KEY_PAGE_UP)?1:0)-(key(w,GLFW.GLFW_KEY_PAGE_DOWN)?1:0);
        double a=Math.toRadians(yaw);
        position=position.add((-Math.sin(a)*forward-Math.cos(a)*side)*speed,vertical*speed,(Math.cos(a)*forward-Math.sin(a)*side)*speed);
    }
}
