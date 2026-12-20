package TurtleLover1.vapor.paper;

import net.minecraftforge.vapor.VaporPlatform;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Server;
import org.bukkit.Warning;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.command.defaults.PluginsCommand;
import org.bukkit.command.defaults.VersionCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.conversations.ConversationTracker;
import org.bukkit.craftbukkit.scheduler.CraftScheduler;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginLoadOrder;
import org.bukkit.plugin.SimplePluginManager;
import org.bukkit.plugin.SimpleServicesManager;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.plugin.messaging.StandardMessenger;
import org.bukkit.util.permissions.DefaultPermissions;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

final class PaperServer implements InvocationHandler {
    private static final int[] TPS_WINDOWS = {1, 5, 15};
    private final VaporPlatform platform;
    private final Logger logger;
    private final Thread serverThread = Thread.currentThread();
    private final File pluginsDirectory = new File("plugins");
    private final Map<UUID, PaperWorld> worlds = new ConcurrentHashMap<>();
    private final Map<UUID, PaperSender> players = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Runnable> pending = new ConcurrentLinkedQueue<>();
    private final Server server = proxy(Server.class, this);
    private final Commands commands;
    private final SimplePluginManager plugins;
    private final SimpleServicesManager services = new SimpleServicesManager();
    private final StandardMessenger messenger = new StandardMessenger();
    private final ConsoleCommandSender console;
    private final CraftScheduler scheduler;
    private final YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("bukkit.yml"));
    private final YamlConfiguration spigotConfig = YamlConfiguration.loadConfiguration(new File("spigot.yml"));
    private final double[] tps = {20, 20, 20};
    private long lastSample = System.nanoTime();
    private int sampledTicks;

    PaperServer(VaporPlatform platform, Logger logger) {
        this.platform = platform;
        this.logger = logger;
        commands = new Commands(server);
        plugins = new SimplePluginManager(server, commands);
        Bukkit.setServer(server);
        DefaultPermissions.registerCorePermissions();
        scheduler = new CraftScheduler();
        console = proxy(ConsoleCommandSender.class, new PaperSender(this, null, null,
            new ConversationTracker(), true));
    }

    void enable() throws IOException {
        if (!pluginsDirectory.isDirectory() && !pluginsDirectory.mkdirs()) {
            throw new IOException("Could not create " + pluginsDirectory.getAbsolutePath());
        }
        plugins.registerInterface(JavaPluginLoader.class);
        Plugin[] loaded = plugins.loadPlugins(pluginsDirectory);
        List<Plugin> ready = new ArrayList<>();
        for (Plugin plugin : loaded) {
            try {
                plugin.getLogger().info("Loading " + plugin.getDescription().getFullName());
                plugin.onLoad();
                ready.add(plugin);
            } catch (Throwable failure) {
                logger.log(Level.SEVERE, "Could not load " + plugin.getName(), failure);
            }
        }
        // Both phases run after Forge has started. Keep their relative order.
        for (PluginLoadOrder phase : PluginLoadOrder.values()) {
            for (Plugin plugin : ready) {
                if (plugin.getDescription().getLoad() == phase) {
                    enable(plugin);
                }
            }
        }
        for (World world : worldList()) {
            plugins.callEvent(new WorldLoadEvent(world));
        }
        logger.info("Paper plugin runtime ready (" + ready.size() + " loaded)");
    }

    private void enable(Plugin plugin) {
        for (Permission permission : plugin.getDescription().getPermissions()) {
            if (plugins.getPermission(permission.getName()) == null) {
                plugins.addPermission(permission);
            }
        }
        plugins.enablePlugin(plugin);
    }

    void disable() {
        plugins.disablePlugins();
        pending.clear();
        players.clear();
        worlds.clear();
    }

    void tick() {
        for (Runnable callback; (callback = pending.poll()) != null;) {
            try {
                callback.run();
            } catch (RuntimeException | LinkageError failure) {
                logger.log(Level.SEVERE, "Could not complete a queued Paper operation", failure);
            }
        }
        scheduler.mainThreadHeartbeat(platform.tick());
        if (++sampledTicks == 20) {
            long now = System.nanoTime();
            double sample = Math.min(20, 20e9 / Math.max(1, now - lastSample));
            synchronized (tps) {
                for (int i = 0; i < tps.length; i++) {
                    double weight = Math.exp(-1.0 / (60 * TPS_WINDOWS[i]));
                    tps[i] = tps[i] * weight + sample * (1 - weight);
                }
            }
            sampledTicks = 0;
            lastSample = now;
        }
    }

    void playerJoined(Object nativePlayer) {
        VaporPlatform.PlayerView player = platform.player(nativePlayer);
        if (player != null) {
            plugins.callEvent(new PlayerJoinEvent(player(player), null));
        }
    }

    void playerQuit(Object nativePlayer) {
        VaporPlatform.PlayerView player = platform.player(nativePlayer);
        if (player != null) {
            plugins.callEvent(new PlayerQuitEvent(player(player), null));
            players.remove(player.id());
        }
    }

    void worldLoaded(Object nativeWorld) {
        VaporPlatform.WorldView world = platform.world(nativeWorld);
        if (world != null) {
            plugins.callEvent(new WorldLoadEvent(world(world)));
        }
    }

    void worldUnloaded(Object nativeWorld) {
        VaporPlatform.WorldView world = platform.world(nativeWorld);
        if (world != null) {
            plugins.callEvent(new WorldUnloadEvent(world(world)));
            worlds.remove(world.id());
        }
    }

    Server api() {
        return server;
    }

    Logger logger() {
        return logger;
    }

    void onServerThread(Runnable callback) {
        if (Thread.currentThread() == serverThread) {
            callback.run();
        } else {
            pending.add(callback);
        }
    }

    void requireServerThread() {
        if (Thread.currentThread() != serverThread) {
            throw new IllegalStateException("This operation must run on the Forge server thread");
        }
    }

    Player player(VaporPlatform.PlayerView view) {
        PaperSender handler = players.computeIfAbsent(view.id(),
            id -> new PaperSender(this, view.sender(), view, new ConversationTracker(), false));
        handler.bind(view);
        return handler.player();
    }

    List<Player> playerList() {
        List<Player> available = new ArrayList<>();
        for (VaporPlatform.PlayerView player : platform.players()) {
            available.add(player(player));
        }
        return available;
    }

    boolean isOnline(UUID id) {
        return platform.players().stream().anyMatch(player -> player.id().equals(id));
    }

    World world(VaporPlatform.WorldView view) {
        PaperWorld handler = worlds.computeIfAbsent(view.id(), id -> new PaperWorld(this, view));
        handler.bind(view);
        return handler.world();
    }

    private List<World> worldList() {
        List<World> available = new ArrayList<>();
        for (VaporPlatform.WorldView world : platform.worlds()) {
            available.add(world(world));
        }
        return available;
    }

    private World findWorld(Object key) {
        for (World world : worldList()) {
            if (key.equals(world.getUID()) || world.getName().equalsIgnoreCase(key.toString())) {
                return world;
            }
        }
        return null;
    }

    private List<Player> matchPlayers(String name) {
        List<Player> matches = new ArrayList<>();
        for (Player player : playerList()) {
            if (player.getName().equalsIgnoreCase(name)) {
                return Collections.singletonList(player);
            }
            if (player.getName().toLowerCase(java.util.Locale.ROOT).startsWith(name.toLowerCase(java.util.Locale.ROOT))) {
                matches.add(player);
            }
        }
        return matches;
    }

    private Player findPlayer(Object key, boolean exact) {
        if (!exact && key instanceof String) {
            List<Player> matches = matchPlayers((String) key);
            return matches.isEmpty() ? null : matches.get(0);
        }
        for (Player player : playerList()) {
            if (key.equals(player.getUniqueId()) || player.getName().equalsIgnoreCase(key.toString())) {
                return player;
            }
        }
        return null;
    }

    private int broadcast(String message, String permission) {
        int recipients = 0;
        for (Player player : playerList()) {
            if (player.hasPermission(permission)) {
                player.sendMessage(message);
                recipients++;
            }
        }
        return recipients;
    }

    private boolean dispatch(CommandSender sender, String command) {
        requireServerThread();
        if (commands.dispatch(sender, command)) {
            return true;
        }
        // Never upgrade a plugin-provided or wrapped sender to the Forge console.
        if (sender == console) {
            return platform.execute(command, null);
        }
        if (Proxy.isProxyClass(sender.getClass()) && Proxy.getInvocationHandler(sender) instanceof PaperSender) {
            VaporPlatform.Sender nativeSender = ((PaperSender) Proxy.getInvocationHandler(sender)).nativeSender();
            return nativeSender != null && platform.execute(command, nativeSender);
        }
        return false;
    }

    private final Server.Spigot spigot = new Server.Spigot() {
        @Override
        public YamlConfiguration getConfig() {
            return spigotConfig;
        }

        @Override
        public double[] getTPS() {
            synchronized (tps) {
                return tps.clone();
            }
        }
    };

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "getName": return "Vapor";
            case "getVersion": return "Vapor (MC: 1.7.10)";
            case "getBukkitVersion": return "1.7.10-R0.1-SNAPSHOT";
            case "getPluginManager": return plugins;
            case "getScheduler": return scheduler;
            case "getServicesManager": return services;
            case "getMessenger": return messenger;
            case "getConsoleSender": return console;
            case "getLogger": return logger;
            case "isPrimaryThread": return Thread.currentThread() == serverThread;
            case "getOnlinePlayers": return Collections.unmodifiableList(playerList());
            case "_INVALID_getOnlinePlayers": return playerList().toArray(new Player[0]);
            case "getPlayer": return findPlayer(args[0], false);
            case "getPlayerExact": return findPlayer(args[0], true);
            case "matchPlayer": return matchPlayers((String) args[0]);
            case "getWorlds": return Collections.unmodifiableList(worldList());
            case "getWorld": return findWorld(args[0]);
            case "getWorldContainer": return new File(".");
            case "getMaxPlayers": return platform.maxPlayers();
            case "getPort": return platform.port();
            case "getIp": return platform.ip();
            case "getMotd": return platform.motd();
            case "getServerName": return platform.levelName();
            case "getServerId": return platform.levelName();
            case "getViewDistance": return platform.viewDistance();
            case "getWorldType": return platform.levelType();
            case "getGenerateStructures": return platform.generateStructures();
            case "getOnlineMode": return platform.onlineMode();
            case "getAllowFlight": return platform.allowFlight();
            case "getAllowNether": return platform.allowNether();
            case "getAllowEnd": return config.getBoolean("settings.allow-end", true);
            case "isHardcore": return platform.hardcore();
            case "getDefaultGameMode": return GameMode.getByValue(platform.gameMode());
            case "getSpawnRadius": return platform.spawnRadius();
            case "getIdleTimeout": return platform.idleTimeout();
            case "setIdleTimeout": platform.idleTimeout((Integer) args[0]); return null;
            case "hasWhitelist": return platform.whitelist();
            case "setWhitelist": platform.whitelist((Boolean) args[0]); return null;
            case "savePlayers": platform.savePlayers(); return null;
            case "shutdown": platform.shutdown(); return null;
            case "getWarningState": return Warning.WarningState.DEFAULT;
            case "getUpdateFolder": return config.getString("settings.update-folder", "update");
            case "getUpdateFolderFile": return new File(pluginsDirectory, server.getUpdateFolder());
            case "getConnectionThrottle": return config.getLong("settings.connection-throttle", 4000);
            case "getShutdownMessage": return config.getString("settings.shutdown-message", "Server closed");
            case "getTicksPerAnimalSpawns": return config.getInt("ticks-per.animal-spawns", 400);
            case "getTicksPerMonsterSpawns": return config.getInt("ticks-per.monster-spawns", 1);
            case "getMonsterSpawnLimit": return config.getInt("spawn-limits.monsters", 70);
            case "getAnimalSpawnLimit": return config.getInt("spawn-limits.animals", 15);
            case "getWaterAnimalSpawnLimit": return config.getInt("spawn-limits.water-animals", 5);
            case "getAmbientSpawnLimit": return config.getInt("spawn-limits.ambient", 15);
            case "getCommandAliases": return Collections.emptyMap();
            case "getPluginCommand":
                Command command = commands.getCommand((String) args[0]);
                return command instanceof PluginCommand ? command : null;
            case "dispatchCommand": return dispatch((CommandSender) args[0], (String) args[1]);
            case "broadcastMessage": return broadcast((String) args[0], Server.BROADCAST_CHANNEL_USERS);
            case "broadcast": return broadcast((String) args[0], (String) args[1]);
            case "spigot": return spigot;
            default: return unsupported(proxy, method, args);
        }
    }

    private final class Commands extends SimpleCommandMap {
        Commands(Server server) {
            super(server);
        }

        @Override
        public boolean register(String label, String prefix, Command command) {
            boolean registered = super.register(label, prefix, command);
            if (command instanceof PluginCommand || command instanceof PluginsCommand || command instanceof VersionCommand) {
                for (Map.Entry<String, Command> entry : knownCommands.entrySet()) {
                    if (entry.getValue() == command) {
                        platform.registerCommand(entry.getKey(), new NativeCommand());
                    }
                }
            }
            return registered;
        }
    }

    private final class NativeCommand implements VaporPlatform.PluginCommand {
        @Override
        public void execute(VaporPlatform.Sender sender, String label, String[] arguments) {
            commands.dispatch(wrap(sender), commandLine(label, arguments));
        }

        @Override
        public List<String> complete(VaporPlatform.Sender sender, String label, String[] arguments) {
            return commands.tabComplete(wrap(sender), label + " " + String.join(" ", arguments));
        }

        private CommandSender wrap(VaporPlatform.Sender sender) {
            VaporPlatform.PlayerView player = sender.player();
            if (player != null) {
                return player(player);
            }
            if (sender.console()) {
                return console;
            }
            return proxy(CommandSender.class, new PaperSender(PaperServer.this, sender, null, null, false));
        }
    }

    private static String commandLine(String label, String[] arguments) {
        return arguments.length == 0 ? label : label + " " + String.join(" ", arguments);
    }

    static <T> T proxy(Class<T> api, InvocationHandler handler) {
        return api.cast(Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, handler));
    }

    static Object unsupported(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "equals": return proxy == args[0];
            case "hashCode": return System.identityHashCode(proxy);
            case "toString": return "Vapor " + proxy.getClass().getInterfaces()[0].getSimpleName();
            default: throw new UnsupportedOperationException("Vapor does not implement " + method);
        }
    }
}
