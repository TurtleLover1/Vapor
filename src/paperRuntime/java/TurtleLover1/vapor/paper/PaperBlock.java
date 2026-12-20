package TurtleLover1.vapor.paper;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Objects;

final class PaperBlock implements InvocationHandler {
    private final PaperWorld world;
    private final int x;
    private final int y;
    private final int z;

    PaperBlock(PaperWorld world, int x, int y, int z) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    private boolean physics(Object[] args, int position) {
        return args.length <= position || (Boolean) args[position];
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "getX": return x;
            case "getY": return y;
            case "getZ": return z;
            case "getWorld": return world.world();
            case "getChunk": return world.world().getChunkAt(x >> 4, z >> 4);
            case "getTypeId": return world.handle().blockId(x, y, z);
            case "getType": return Material.getMaterial(world.handle().blockId(x, y, z));
            case "getData": return world.handle().blockData(x, y, z);
            case "getLightLevel": return world.handle().blockLight(x, y, z);
            case "isEmpty": return world.handle().blockId(x, y, z) == 0;
            case "isLiquid": return world.handle().liquid(x, y, z);
            case "setType":
                world.requireServerThread();
                Material type = (Material) args[0];
                if (!type.isBlock()) {
                    throw new IllegalArgumentException("Expected a block material");
                }
                world.handle().setBlock(x, y, z, type.getId(), (byte) 0, physics(args, 1));
                return null;
            case "setTypeId":
                world.requireServerThread();
                return world.handle().setBlock(x, y, z, (Integer) args[0], (byte) 0, physics(args, 1));
            case "setTypeIdAndData":
                world.requireServerThread();
                return world.handle().setBlock(x, y, z, (Integer) args[0], (Byte) args[1], (Boolean) args[2]);
            case "setData":
                world.requireServerThread();
                world.handle().setBlockData(x, y, z, (Byte) args[0], physics(args, 1));
                return null;
            case "getLocation":
                if (args == null) {
                    return new Location(world.world(), x, y, z);
                }
                Location target = (Location) args[0];
                if (target != null) {
                    target.setWorld(world.world());
                    target.setX(x);
                    target.setY(y);
                    target.setZ(z);
                    target.setYaw(0);
                    target.setPitch(0);
                }
                return target;
            case "getRelative":
                if (args[0] instanceof BlockFace) {
                    BlockFace face = (BlockFace) args[0];
                    int distance = args.length == 1 ? 1 : (Integer) args[1];
                    return world.block(x + face.getModX() * distance, y + face.getModY() * distance,
                        z + face.getModZ() * distance);
                }
                return world.block(x + (Integer) args[0], y + (Integer) args[1], z + (Integer) args[2]);
            case "equals":
                if (args[0] != null && Proxy.isProxyClass(args[0].getClass())
                    && Proxy.getInvocationHandler(args[0]) instanceof PaperBlock) {
                    PaperBlock other = (PaperBlock) Proxy.getInvocationHandler(args[0]);
                    return world == other.world && x == other.x && y == other.y && z == other.z;
                }
                return false;
            case "hashCode": return Objects.hash(world, x, y, z);
            default: return PaperServer.unsupported(proxy, method, args);
        }
    }
}
