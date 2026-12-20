package TurtleLover1.vapor.paper;

import net.minecraftforge.vapor.VaporPlatform;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.conversations.Conversation;
import org.bukkit.conversations.ConversationAbandonedEvent;
import org.bukkit.conversations.ManuallyAbandonedConversationCanceller;
import org.bukkit.craftbukkit.conversations.ConversationTracker;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permissible;
import org.bukkit.permissions.PermissibleBase;
import org.bukkit.permissions.ServerOperator;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.SocketAddress;

final class PaperSender implements InvocationHandler, ServerOperator {
    private final PaperServer server;
    private final ConversationTracker conversations;
    private final boolean console;
    private final PermissibleBase permissions;
    private final Player player;
    private volatile VaporPlatform.Sender sender;
    private volatile VaporPlatform.PlayerView handle;
    private String displayName;

    PaperSender(PaperServer server, VaporPlatform.Sender sender, VaporPlatform.PlayerView handle,
                ConversationTracker conversations, boolean console) {
        this.server = server;
        this.sender = sender;
        this.handle = handle;
        this.conversations = conversations;
        this.console = console;
        permissions = new PermissibleBase(this);
        player = handle == null ? null : PaperServer.proxy(Player.class, this);
    }

    void bind(VaporPlatform.PlayerView handle) {
        this.handle = handle;
        sender = handle.sender();
    }

    Player player() { return player; }
    VaporPlatform.Sender nativeSender() { return sender; }

    @Override
    public boolean isOp() {
        return console || (handle != null ? handle.operator() : sender.operator());
    }

    @Override
    public void setOp(boolean enabled) {
        if (handle == null) {
            throw new UnsupportedOperationException("Only a player can change operator status");
        }
        server.requireServerThread();
        handle.operator(enabled);
        permissions.recalculatePermissions();
    }

    private void send(Object message) {
        if (message instanceof String[]) {
            for (String line : (String[]) message) {
                send(line);
            }
        } else if (console) {
            server.logger().info(ChatColor.stripColor((String) message));
        } else {
            sender.message((String) message);
        }
    }

    private Location location() {
        double[] pos = handle.position();
        return new Location(server.world(handle.world()), pos[0], pos[1], pos[2], (float) pos[3], (float) pos[4]);
    }

    private boolean teleport(Location target) {
        if (target.getWorld() != player.getWorld() || !server.api().isPrimaryThread()) {
            return false;
        }
        handle.relocate(target.getX(), target.getY(), target.getZ(), target.getYaw(), target.getPitch());
        return true;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if (method.getDeclaringClass() == Permissible.class) {
            try {
                return method.invoke(permissions, args);
            } catch (InvocationTargetException exception) {
                throw exception.getCause();
            }
        }
        switch (method.getName()) {
            case "getServer": return server.api();
            case "getName": return console ? "CONSOLE" : sender.name();
            case "sendMessage":
            case "sendRawMessage": send(args[0]); return null;
            case "isOp": return isOp();
            case "setOp": setOp((Boolean) args[0]); return null;
            case "isConversing": return conversations != null && conversations.isConversing();
            case "beginConversation": return conversations.beginConversation((Conversation) args[0]);
            case "acceptConversationInput": conversations.acceptConversationInput((String) args[0]); return null;
            case "abandonConversation":
                Conversation conversation = (Conversation) args[0];
                conversations.abandonConversation(conversation, args.length == 2
                    ? (ConversationAbandonedEvent) args[1]
                    : new ConversationAbandonedEvent(conversation, new ManuallyAbandonedConversationCanceller()));
                return null;
            default: return player == null ? PaperServer.unsupported(proxy, method, args) : invokePlayer(proxy, method, args);
        }
    }

    private Object invokePlayer(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "getUniqueId": return handle.id();
            case "isOnline": return server.isOnline(handle.id());
            case "getPlayer": return player;
            case "getWorld": return server.world(handle.world());
            case "getLocation":
                Location location = location();
                if (args == null) {
                    return location;
                }
                Location output = (Location) args[0];
                if (output == null) {
                    return null;
                }
                output.setWorld(location.getWorld());
                output.setX(location.getX());
                output.setY(location.getY());
                output.setZ(location.getZ());
                output.setYaw(location.getYaw());
                output.setPitch(location.getPitch());
                return output;
            case "getDisplayName": return displayName == null ? handle.name() : displayName;
            case "setDisplayName": displayName = (String) args[0]; return null;
            case "getPlayerListName": return handle.name();
            case "getAddress":
                SocketAddress address = handle.address();
                return address instanceof InetSocketAddress ? address : null;
            case "getHealth": return (double) handle.health();
            case "getMaxHealth": return (double) handle.maxHealth();
            case "setHealth":
                server.requireServerThread();
                double health = ((Number) args[0]).doubleValue();
                if (!Double.isFinite(health) || health < 0 || health > handle.maxHealth()) {
                    throw new IllegalArgumentException("Health is outside the entity's maximum");
                }
                handle.health((float) health);
                return null;
            case "isDead": return handle.dead();
            case "getGameMode": return GameMode.getByValue(handle.gameMode());
            case "setGameMode":
                server.requireServerThread(); handle.gameMode(((GameMode) args[0]).getValue()); return null;
            case "kickPlayer":
                server.requireServerThread(); handle.kick((String) args[0]); return null;
            case "performCommand": return server.api().dispatchCommand(player, (String) args[0]);
            case "teleport":
                return teleport(args[0] instanceof Location ? (Location) args[0]
                    : ((org.bukkit.entity.Entity) args[0]).getLocation());
            default: return PaperServer.unsupported(proxy, method, args);
        }
    }
}
