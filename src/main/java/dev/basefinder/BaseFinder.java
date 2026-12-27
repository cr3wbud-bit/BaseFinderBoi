package dev.basefinder;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import java.util.*;

/** Client-side overlay. Only examines chunks already present in the client. */
public final class BaseFinder implements ClientModInitializer {
    static KeyMapping menuKey;
    static boolean blockEsp, baseEsp;
    static final List<Block> catalog = new ArrayList<>();
    static final List<String> blockNames = new ArrayList<>();
    static final Map<Block,Integer> ids = new IdentityHashMap<>();
    static final Set<Integer> selected = new HashSet<>(Arrays.asList(0,1,2,3,4));
    static void initCatalog() {
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b == Blocks.AIR || b == Blocks.CAVE_AIR || b == Blocks.VOID_AIR) continue;
            if (b instanceof ShulkerBoxBlock) { ids.put(b,0); continue; }
            if (b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST) { ids.put(b,1); continue; }
            if (b == Blocks.ANCIENT_DEBRIS) { ids.put(b,2); continue; }
            if (b == Blocks.GILDED_BLACKSTONE) { ids.put(b,3); continue; }
            if (b == Blocks.DIAMOND_BLOCK) { ids.put(b,4); continue; }
            catalog.add(b);
        }
        catalog.sort(Comparator.comparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
        blockNames.addAll(Arrays.asList(NAMES));
        for (Block b : catalog) {
            ids.put(b,blockNames.size());
            blockNames.add(BuiltInRegistries.BLOCK.getKey(b).toString().replace("minecraft:", "").replace('_',' '));
        }
    }
    static int color(int id) {
        if (id < COLORS.length) return COLORS[id];
        return 0xff000000 | (java.awt.Color.HSBtoRGB((id*0.6180339f)%1f,.65f,1f)&0xffffff);
    }
    static int range = 8;
    static final int[] COLORS = {0xffb56aff, 0xffffa43b, 0xffff5252, 0xffffdd55, 0xff42e9ff};
    static final String[] NAMES = {"Shulker", "Chest", "Ancient debris", "Gilded blackstone", "Diamond block"};
    static ClientLevel world;
    static final List<Hit> hits = new ArrayList<>();
    static final List<Hit> bases = new ArrayList<>();
    static List<int[]> queue = new ArrayList<>();
    static int cursor, wait, centerX, centerZ;
    record Hit(int x, int y, int z, int type, String label) {}
    static final class Group {
        int storage, crops, machines, count, sx, sy, sz;
        final Set<Long> chests = new HashSet<>();
        int pairs;
        void add(int x, int y, int z, int kind) {
            if (kind == 0) {
                storage++;
                if (chests.contains(key(x-1,z,y))) pairs++;
                if (chests.contains(key(x,z-1,y))) pairs++;
                chests.add(key(x,z,y));
            } else if (kind == 1) crops++; else machines++;
            count++; sx += x; sy += y; sz += z;
        }
        static long key(int x,int z,int y) { return ((long)(x & 15)<<16) | ((long)(z & 15)<<12) | (y & 4095); }
        void finish(boolean underground) {
            int score = Math.min(storage, 8)*2 + Math.min(pairs, 5)*2
                + Math.min(crops / 8, 6) + Math.min(machines, 6);
            if ((storage >= 12 && pairs >= 4) || (crops >= 64 && machines >= 4)) {
                bases.add(new Hit(sx/count, sy/count, sz/count, 5,
                    (underground ? "Below" : "Surface") + " base? " + score));
            }
        }
    }
    @Override public void onInitializeClient() {
        initCatalog();
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("basefinder", "main"));
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.basefinder.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_X, category));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menuKey.consumeClick()) {
                if (mc.player != null && mc.gui.screen() == null) mc.setScreenAndShow(new Menu());
            }
            FreeCamera.tick(mc);
            tick(mc);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("basefinder", "overlay"), (g, delta) -> draw(g));
    }
    static void reset() { hits.clear(); bases.clear(); queue.clear(); cursor=0; wait=0; }
    static void tick(Minecraft mc) {
        if (mc.level != world) { world=mc.level; reset(); }
        if (world == null || mc.player == null || (!blockEsp && !baseEsp)) return;
        Camera cam = mc.gameRenderer.mainCamera();
        Vec3 p = cam.position();
        int cx = (int)Math.floor(p.x / 16), cz = (int)Math.floor(p.z / 16);
        if (queue.isEmpty() || cx != centerX || cz != centerZ) {
            if (wait > 0 && cx == centerX && cz == centerZ) { wait--; return; }
            reset(); centerX=cx; centerZ=cz;
            for (int dx=-range; dx<=range; dx++) for (int dz=-range; dz<=range; dz++)
                if (dx*dx+dz*dz <= range*range) queue.add(new int[]{cx+dx,cz+dz,dx*dx+dz*dz});
            queue.sort(Comparator.comparingInt(a -> a[2]));
        }
        // Limit work per tick. Re-scan after a short delay to refresh changed blocks.
        int budget = 4;
        while (cursor < queue.size() && budget-- > 0) {
            int[] c = queue.get(cursor++);
            LevelChunk chunk = world.getChunkSource().getChunk(c[0], c[1], false);
            if (chunk != null && world.getChunkSource().hasChunk(c[0], c[1])) scan(chunk,c[0],c[1]);
        }
        if (cursor >= queue.size()) { queue.clear(); wait=100; }
    }
    static int type(BlockState s) { return ids.getOrDefault(s.getBlock(),-1); }
    static boolean selected(BlockState s) { return selected.contains(type(s)); }
    static int farmKind(BlockState s) {
        if (s.is(Blocks.WHEAT) || s.is(Blocks.CARROTS) || s.is(Blocks.POTATOES) || s.is(Blocks.BEETROOTS)
            || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO) || s.is(Blocks.NETHER_WART)) return 1;
        if (s.is(Blocks.HOPPER) || s.is(Blocks.PISTON) || s.is(Blocks.STICKY_PISTON) || s.is(Blocks.OBSERVER)
            || s.is(Blocks.DISPENSER) || s.is(Blocks.DROPPER) || s.is(Blocks.REDSTONE_WIRE)) return 2;
        return -1;
    }
    static void scan(LevelChunk chunk, int cx, int cz) {
        Group surface = new Group(), below = new Group();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i=0; i<sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir()) continue;
            if (!section.maybeHas(s -> (blockEsp && selected(s)) || (baseEsp && (type(s)==0 || type(s)==1 || farmKind(s)>=0)))) continue;
            int y0 = chunk.getMinY() + i*16;
            for (int y=0;y<16;y++) for (int z=0;z<16;z++) for (int x=0;x<16;x++) {
                BlockState s=section.getBlockState(x,y,z);
                int t=type(s), farm=baseEsp ? farmKind(s) : -1;
                if (!(blockEsp && selected.contains(t)) && !(baseEsp && (t==0 || t==1 || farm>=0))) continue;
                int wx=cx*16+x, wy=y0+y, wz=cz*16+z;
                if (blockEsp && selected.contains(t)) hits.add(new Hit(wx,wy,wz,t,blockNames.get(t)));
                if (baseEsp && (t==0 || t==1 || farm>=0)) {
                    boolean underground = wy < chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-3;
                    (underground ? below : surface).add(x,wy,z, t==0 || t==1 ? 0 : farm);
                }
            }
        }
        // Convert group-local X/Z to world coordinates after aggregation.
        int start=bases.size();
        surface.finish(false); below.finish(true);
        for (int i=start;i<bases.size();i++) {
            Hit h=bases.get(i); bases.set(i,new Hit(cx*16+h.x, h.y, cz*16+h.z,h.type,h.label));
        }
    }
    static final class Menu extends Screen {
        String status="";
        Menu() { super(Component.literal("BaseFinder")); }
        @Override protected void init() {
            int x=width/2-100, y=height/2-90;
            addRenderableWidget(Button.builder(label("BlockESP",blockEsp), b -> {blockEsp=!blockEsp; reset(); b.setMessage(label("BlockESP",blockEsp));}).bounds(x,y,200,20).build());
            addRenderableWidget(Button.builder(label("BaseESP",baseEsp), b -> {baseEsp=!baseEsp; reset(); b.setMessage(label("BaseESP",baseEsp));}).bounds(x,y+24,200,20).build());
            addRenderableWidget(Button.builder(label("Freecam",FreeCamera.active), b -> {
                FreeCamera.toggle(Minecraft.getInstance()); status=FreeCamera.active?"Arrows: move | IJKL: look | PgUp/Dn: height":"";
                b.setMessage(label("Freecam",FreeCamera.active));
            }).bounds(x,y+48,200,20).build());
            addRenderableWidget(Button.builder(Component.literal("Choose blocks"), b -> Minecraft.getInstance().setScreenAndShow(new Picker())).bounds(x,y+72,200,20).build());
            addRenderableWidget(Button.builder(Component.literal("[-] Range"), b -> {range=Math.max(1,range-1);reset();}).bounds(x,y+100,98,20).build());
            addRenderableWidget(Button.builder(Component.literal("[+]"), b -> {range=Math.min(32,range+1);reset();}).bounds(x+102,y+100,98,20).build());
        }
        static Component label(String name,boolean on) { return Component.literal(name+"  "+(on?"ON":"OFF")); }
        @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
            super.extractRenderState(g,mx,my,delta);
            g.centeredText(font,Component.literal("BaseFinder"),width/2,height/2-96,0xffffffff);
            g.centeredText(font,Component.literal(status.isEmpty()?"X to close":status),width/2,height/2+44,0xffbbbbbb);
            g.centeredText(font,Component.literal("Range: "+range+" chunks"),width/2,height/2+58,0xffbbbbbb);
        }
        @Override public boolean keyPressed(KeyEvent e) {
            if (menuKey.matches(e)) { onClose(); return true; }
            return super.keyPressed(e);
        }
        @Override public boolean isPauseScreen() { return false; }
    }
    static final class Picker extends Screen {
        EditBox search;
        int page;
        List<Integer> filtered = new ArrayList<>();
        final List<Button> rows = new ArrayList<>();
        Picker() { super(Component.literal("Choose blocks")); }
        void filter(String q) {
            filtered.clear(); page=0;
            for (int i=0;i<blockNames.size();i++) if (blockNames.get(i).contains(q.toLowerCase(Locale.ROOT))) filtered.add(i);
            refresh();
        }
        void refresh() {
            for (int i=0;i<rows.size();i++) {
                int index=page*8+i;
                Button b=rows.get(i); b.visible=index<filtered.size();
                if (b.visible) { int id=filtered.get(index); b.setMessage(Menu.label(blockNames.get(id),selected.contains(id))); }
            }
        }
        @Override protected void init() {
            int x=width/2-110, y=Math.max(24,height/2-120);
            search=new EditBox(font,x,y,220,20,Component.literal("Search blocks"));
            search.setHint(Component.literal("Search blocks"));
            addRenderableWidget(search);
            rows.clear();
            for (int i=0;i<8;i++) {
                final int row=i;
                Button b=Button.builder(Component.literal(""), btn -> {
                    int n=page*8+row; if(n>=filtered.size()) return;
                    int id=filtered.get(n); if(!selected.remove(id)) selected.add(id);
                    reset(); refresh();
                }).bounds(x,y+24+i*21,220,20).build();
                rows.add(b); addRenderableWidget(b);
            }
            addRenderableWidget(Button.builder(Component.literal("<"), b -> {page=Math.max(0,page-1);refresh();}).bounds(x,y+194,48,20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> {page=Math.min(Math.max(0,(filtered.size()-1)/8),page+1);refresh();}).bounds(x+52,y+194,48,20).build());
            addRenderableWidget(Button.builder(Component.literal("Back"), b -> Minecraft.getInstance().setScreenAndShow(new Menu())).bounds(x+104,y+194,116,20).build());
            search.setResponder(this::filter); filter("");
        }
        @Override public boolean keyPressed(KeyEvent e) {
            if (menuKey.matches(e)) { Minecraft.getInstance().setScreenAndShow(null); return true; }
            return super.keyPressed(e);
        }
        @Override public boolean isPauseScreen() { return false; }
    }
    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || (!blockEsp && !baseEsp)) return;
        Camera cam=mc.gameRenderer.mainCamera();
        Vec3 p=cam.position();
        Vector3fc forward=cam.forwardVector(), left=cam.leftVector(), up=cam.upVector();
        int w=g.guiWidth(), h=g.guiHeight();
        double fov=mc.options.fov().get();
        double focal=h/(2*Math.tan(Math.toRadians(fov)/2));
        int drawn=0;
        if (baseEsp) for (Hit hit : bases) {
            if (drawn>=80) break;
            if (project(g,mc,hit,p,forward,left,up,w,h,focal,true)) drawn++;
        }
        drawn=0;
        if (blockEsp) for (Hit hit : hits) {
            if (drawn>=300) break;
            if (project(g,mc,hit,p,forward,left,up,w,h,focal,false)) drawn++;
        }
    }
    static void line(GuiGraphicsExtractor g,int x1,int y1,int x2,int y2,int color) {
        int steps=Math.max(1,Math.max(Math.abs(x2-x1),Math.abs(y2-y1))/4);
        for(int i=0;i<=steps;i++) {
            int x=x1+(x2-x1)*i/steps, y=y1+(y2-y1)*i/steps;
            g.fill(x,y,x+2,y+2,color);
        }
    }
    static boolean project(GuiGraphicsExtractor g,Minecraft mc,Hit hit,Vec3 p,Vector3fc f,Vector3fc l,Vector3fc u,int w,int h,double focal,boolean base) {
        double dx=hit.x+.5-p.x, dy=hit.y+.5-p.y, dz=hit.z+.5-p.z;
        double depth=dx*f.x()+dy*f.y()+dz*f.z();
        if (depth<1 || dx*dx+dy*dy+dz*dz > (range*16.0)*(range*16.0)) return false;
        double sx=w*.5 - (dx*l.x()+dy*l.y()+dz*l.z())*focal/depth;
        double sy=h*.5 - (dx*u.x()+dy*u.y()+dz*u.z())*focal/depth;
        if (sx<0 || sx>w || sy<0 || sy>h) return false;
        int x=(int)sx,y=(int)sy;
        if (base) {
            g.text(mc.font,hit.label,x,y,0xffffe066,true);
            g.text(mc.font,"["+hit.x+", "+hit.y+", "+hit.z+"]",x,y+10,0xffeeeeee,true);
        } else {
            int r=Math.max(2,Math.min(35,(int)(focal*.55/depth))), color=color(hit.type);
            if (dx*dx+dy*dy+dz*dz <= 64*64) line(g,w/2,h-3,x,y,color);
            g.fill(x-r,y-r,x+r,y-r+1,color); g.fill(x-r,y+r-1,x+r,y+r,color);
            g.fill(x-r,y-r,x-r+1,y+r,color); g.fill(x+r-1,y-r,x+r,y+r,color);
        }
        return true;
    }
}
