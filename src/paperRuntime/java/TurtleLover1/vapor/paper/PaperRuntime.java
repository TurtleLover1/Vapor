package TurtleLover1.vapor.paper;

import TurtleLover1.vapor.VaporLifecycle;
import TurtleLover1.vapor.VaporLifecycleListener;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.vapor.VaporPlatform;

import java.util.logging.Level;
import java.util.logging.Logger;

public final class PaperRuntime implements VaporLifecycleListener {
    private static final Logger LOGGER = Logger.getLogger("Vapor");
    private PaperServer paper;

    @Override
    public void onVaporLifecycle(VaporLifecycle lifecycle, Object server) {
        if (lifecycle == VaporLifecycle.STARTED && paper == null) {
            try {
                paper = new PaperServer(new VaporPlatform(server), LOGGER);
                paper.enable();
                ModContainer owner = Loader.instance().getMinecraftModContainer();
                FMLCommonHandler.instance().bus().register(this, owner);
                MinecraftForge.EVENT_BUS.register(this, owner);
            } catch (Exception | LinkageError failure) {
                LOGGER.log(Level.SEVERE, "Could not start the Paper plugin runtime", failure);
                stop();
            }
        } else if (lifecycle == VaporLifecycle.STOPPING || lifecycle == VaporLifecycle.STOPPED) {
            stop();
        }
    }

    private void stop() {
        if (paper != null) {
            FMLCommonHandler.instance().bus().unregister(this);
            MinecraftForge.EVENT_BUS.unregister(this);
            paper.disable();
            paper = null;
        }
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            paper.tick();
        }
    }

    @SubscribeEvent
    public void playerJoined(PlayerEvent.PlayerLoggedInEvent event) {
        paper.playerJoined(event.player);
    }

    @SubscribeEvent
    public void playerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        paper.playerQuit(event.player);
    }

    @SubscribeEvent
    public void worldLoaded(WorldEvent.Load event) {
        paper.worldLoaded(event.world);
    }

    @SubscribeEvent
    public void worldUnloaded(WorldEvent.Unload event) {
        paper.worldUnloaded(event.world);
    }
}
