package TurtleLover1.vapor.paper;

import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;

final class PaperChunk implements Chunk {
    private final PaperWorld world;
    private final int x;
    private final int z;

    PaperChunk(PaperWorld world, int x, int z) {
        this.world = world;
        this.x = x;
        this.z = z;
    }

    @Override public int getX() { return x; }
    @Override public int getZ() { return z; }
    @Override public World getWorld() { return world.world(); }
    @Override public boolean isLoaded() { return world.handle().chunkLoaded(x, z); }
    @Override public boolean load(boolean generate) {
        world.requireServerThread();
        return world.handle().loadChunk(x, z, generate);
    }
    @Override public boolean load() { return load(true); }

    @Override
    public Block getBlock(int localX, int y, int localZ) {
        if (localX < 0 || localX >= 16 || localZ < 0 || localZ >= 16 || y < 0 || y >= world.handle().height()) {
            throw new IllegalArgumentException("Block coordinates are outside this chunk");
        }
        return world.block((x << 4) + localX, y, (z << 4) + localZ);
    }

    @Override public ChunkSnapshot getChunkSnapshot() { throw unsupported("snapshot"); }
    @Override public ChunkSnapshot getChunkSnapshot(boolean height, boolean biome, boolean temperature) {
        throw unsupported("snapshot");
    }
    @Override public Entity[] getEntities() { throw unsupported("entity enumeration"); }
    @Override public BlockState[] getTileEntities() { throw unsupported("block entity enumeration"); }
    @Override public boolean unload(boolean save, boolean safe) { throw unsupported("forced unload"); }
    @Override public boolean unload(boolean save) { return unload(save, true); }
    @Override public boolean unload() { return unload(true); }

    private UnsupportedOperationException unsupported(String operation) {
        return new UnsupportedOperationException("Vapor does not implement chunk " + operation);
    }
}
