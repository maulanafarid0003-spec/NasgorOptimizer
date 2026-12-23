package id.nasgor.optimizer;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class NasgorOptimizerPlugin extends JavaPlugin {

    private BukkitTask clearTask;
    private BukkitTask chunkGuardTask;
    private int countdown;
    private final Set<Integer> warnedSeconds = new HashSet<>();
    private final Set<Material> protectedMaterials = EnumSet.noneOf(Material.class);

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        startTasks();
        getLogger().info("NasgorOptimizer enabled.");
    }

    @Override
    public void onDisable() {
        stopTasks();
    }

    private void loadSettings() {
        protectedMaterials.clear();
        List<String> mats = getConfig().getStringList("clear-items.protected-materials");
        for (String name : mats) {
            try {
                protectedMaterials.add(Material.valueOf(name.toUpperCase()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        countdown = Math.max(30, getConfig().getInt("clear-items.interval-seconds", 300));
        warnedSeconds.clear();
    }

    private void stopTasks() {
        if (clearTask != null) {
            clearTask.cancel();
            clearTask = null;
        }
        if (chunkGuardTask != null) {
            chunkGuardTask.cancel();
            chunkGuardTask = null;
        }
    }

    private void startTasks() {
        stopTasks();

        if (getConfig().getBoolean("clear-items.enabled", true)) {
            List<Integer> warns = getConfig().getIntegerList("clear-items.warn-at-seconds");
            clearTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
                if (warns.contains(countdown) && !warnedSeconds.contains(countdown)) {
                    warnedSeconds.add(countdown);
                    Bukkit.broadcastMessage("§e[Optimizer] §7Dropped items akan dibersihkan dalam §f" + countdown + "s§7.");
                }

                if (countdown <= 0) {
                    int removed = clearDroppedItems();
                    Bukkit.broadcastMessage("§a[Optimizer] §7Membersihkan §f" + removed + " §7dropped items.");
                    countdown = Math.max(30, getConfig().getInt("clear-items.interval-seconds", 300));
                    warnedSeconds.clear();
                    return;
                }
                countdown--;
            }, 20L, 20L);
        }

        // Cek batas entity per chunk tiap 10 detik
        chunkGuardTask = Bukkit.getScheduler().runTaskTimer(this, this::enforceChunkLimits, 200L, 200L);
    }

    public int clearDroppedItems() {
        int maxAge = getConfig().getInt("clear-items.max-age-ticks", 3600);
        boolean protectNamed = getConfig().getBoolean("clear-items.protect-named-items", true);
        int removed = 0;

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(Item.class)) {
                Item itemEntity = (Item) entity;
                if (itemEntity.getTicksLived() < maxAge) {
                    continue;
                }
                ItemStack stack = itemEntity.getItemStack();
                if (protectedMaterials.contains(stack.getType())) {
                    continue;
                }
                if (protectNamed && stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()) {
                    continue;
                }
                itemEntity.remove();
                removed++;
            }
        }
        return removed;
    }

    private void enforceChunkLimits() {
        int maxItems = getConfig().getInt("chunk-limits.max-items-per-chunk", 120);
        int maxMinecarts = getConfig().getInt("chunk-limits.max-minecarts-per-chunk", 16);

        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                Entity[] entities = chunk.getEntities();
                int itemCount = 0;
                int cartCount = 0;

                for (Entity entity : entities) {
                    if (entity instanceof Item item) {
                        itemCount++;
                        if (itemCount > maxItems) {
                            item.remove();
                        }
                    } else if (entity instanceof Minecart cart) {
                        cartCount++;
                        if (cartCount > maxMinecarts) {
                            cart.remove();
                        }
                    }
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§ePakai: /" + label + " <status|clearitems|reload>");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "status" -> {
                double[] tps = Bukkit.getTPS();
                double mspt = Bukkit.getAverageTickTime();
                sender.sendMessage(String.format(
                        "§a[Optimizer] §7TPS: §f%.2f, %.2f, %.2f §7| MSPT: §f%.2fms §7| Next clear: §f%ds",
                        tps[0], tps[1], tps[2], mspt, countdown
                ));
            }
            case "clearitems" -> {
                int removed = clearDroppedItems();
                sender.sendMessage("§a[Optimizer] §7Removed §f" + removed + " §7old dropped items.");
            }
            case "reload" -> {
                reloadConfig();
                loadSettings();
                startTasks();
                sender.sendMessage("§a[Optimizer] §7Config reloaded.");
            }
            default -> sender.sendMessage("§cSubcommand tidak dikenal.");
        }
        return true;
    }
}
