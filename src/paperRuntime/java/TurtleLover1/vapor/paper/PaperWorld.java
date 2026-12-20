package TurtleLover1.vapor.paper;

import net.minecraftforge.vapor.VaporPlatform;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.logging.Level;
import java.util.stream.Collectors;

final class PaperWorld implements InvocationHandler {
    private final PaperServer server;
    private final World api = PaperServer.proxy(World.class, this);
    private volatile VaporPlatform.WorldView handle;

    PaperWorld(PaperServer server, VaporPlatform.WorldView handle) {
        this.server = server;
        this.handle = handle;
    }

    void bind(VaporPlatform.WorldView handle) {
        this.handle = handle;
    }

    World world() {
        return api;
    }

    VaporPlatform.WorldView handle() {
        return handle;
    }

    void requireServerThread() {
        server.requireServerThread();
    }

    Block block(int x, int y, int z) {
        return PaperServer.proxy(Block.class, new PaperBlock(this, x, y, z));
    }

    private void loadAsync(Object[] args) {
        int x = chunkX(args);
        int z = chunkZ(args);
        World.ChunkLoadCallback callback = Objects.requireNonNull(
            (World.ChunkLoadCallback) args[args.length - 1], "callback");
        server.onServerThread(() -> handle.loadChunkAsync(x, z, () -> {
            try {
                callback.onLoad(new PaperChunk(this, x, z));
            } catch (RuntimeException | LinkageError failure) {
                server.logger().log(Level.SEVERE, "Paper chunk callback failed", failure);
            }
        }));
    }

    private static int chunkX(Object[] args) {
        if (args[0] instanceof Chunk) { return ((Chunk) args[0]).getX(); }
        if (args[0] instanceof Location) { return ((Location) args[0]).getBlockX() >> 4; }
        if (args[0] instanceof Block) { return ((Block) args[0]).getX() >> 4; }
        return (Integer) args[0];
    }

    private static int chunkZ(Object[] args) {
        if (args[0] instanceof Chunk) { return ((Chunk) args[0]).getZ(); }
        if (args[0] instanceof Location) { return ((Location) args[0]).getBlockZ() >> 4; }
        if (args[0] instanceof Block) { return ((Block) args[0]).getZ() >> 4; }
        return (Integer) args[1];
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "getName": return handle.name();
            case "getUID": return handle.id();
            case "getSeed": return handle.seed();
            case "getTime": return Math.floorMod(handle.time(), 24000L);
            case "setTime":
                requireServerThread();
                long current = handle.time();
                handle.time(current + Math.floorMod((Long) args[0] - Math.floorMod(current, 24000L), 24000L));
                return null;
            case "getFullTime": return handle.time();
            case "setFullTime": requireServerThread(); handle.time((Long) args[0]); return null;
            case "getMaxHeight": return handle.height();
            case "getWorldFolder": return handle.directory();
            case "getEnvironment":
                World.Environment environment = World.Environment.getEnvironment(handle.dimension());
                return environment == null ? World.Environment.NORMAL : environment;
            case "getSpawnLocation":
                int[] spawn = handle.spawn();
                return new Location(api, spawn[0], spawn[1], spawn[2]);
            case "getPlayers":
                return server.playerList().stream().filter(player -> player.getWorld().equals(api))
                    .collect(Collectors.toList());
            case "getBlockAt":
                if (args.length == 1) {
                    Location location = (Location) args[0];
                    return block(location.getBlockX(), location.getBlockY(), location.getBlockZ());
                }
                return block((Integer) args[0], (Integer) args[1], (Integer) args[2]);
            case "getBlockTypeIdAt":
                if (args.length == 1) {
                    Location location = (Location) args[0];
                    return handle.blockId(location.getBlockX(), location.getBlockY(), location.getBlockZ());
                }
                return handle.blockId((Integer) args[0], (Integer) args[1], (Integer) args[2]);
            case "isChunkLoaded": return handle.chunkLoaded(chunkX(args), chunkZ(args));
            case "loadChunk":
                requireServerThread();
                boolean loaded = handle.loadChunk(chunkX(args), chunkZ(args), args.length != 3 || (Boolean) args[2]);
                return method.getReturnType() == Void.TYPE ? null : loaded;
            case "getChunkAt":
                requireServerThread();
                int chunkX = chunkX(args);
                int chunkZ = chunkZ(args);
                handle.loadChunk(chunkX, chunkZ, true);
                return new PaperChunk(this, chunkX, chunkZ);
            case "getChunkAtAsync": loadAsync(args); return null;
            case "getHighestBlockAt":
                int x = args.length == 1 ? ((Location) args[0]).getBlockX() : (Integer) args[0];
                int z = args.length == 1 ? ((Location) args[0]).getBlockZ() : (Integer) args[1];
                return block(x, handle.highestBlock(x, z), z);
            case "getHighestBlockYAt":
                if (args.length == 1) {
                    Location location = (Location) args[0];
                    return handle.highestBlock(location.getBlockX(), location.getBlockZ());
                }
                return handle.highestBlock((Integer) args[0], (Integer) args[1]);
            case "hasStorm": return handle.storm();
            case "setStorm": requireServerThread(); handle.storm((Boolean) args[0]); return null;
            case "isThundering": return handle.thunder();
            case "setThundering": requireServerThread(); handle.thunder((Boolean) args[0]); return null;
            default: return PaperServer.unsupported(proxy, method, args);
        }
    }
}
