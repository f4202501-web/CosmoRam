package ru.cosmo.ram;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class CosmoRamPlugin extends JavaPlugin implements TabCompleter {

    private final Set<Material> protectedItems = EnumSet.of(
            Material.NETHERITE_INGOT, Material.NETHERITE_SCRAP, Material.NETHERITE_BLOCK,
            Material.DIAMOND, Material.DIAMOND_BLOCK, Material.ANCIENT_DEBRIS,
            Material.ENCHANTED_GOLDEN_APPLE, Material.GOLDEN_APPLE, Material.TOTEM_OF_UNDYING,
            Material.MACE, Material.TRIDENT, Material.ELYTRA, Material.BEACON,
            Material.SHULKER_BOX, Material.ECHO_SHARD, Material.NETHER_STAR, Material.DRAGON_EGG
    );

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (getCommand("ram") != null) {
            getCommand("ram").setTabCompleter(this);
        }
        startAutoCleanTask();
        getLogger().info("CosmoRam v1.1.0 (Zero-GC & Folia Ready) успешно загружен!");
    }

    private void startAutoCleanTask() {
        long minutes = getConfig().getLong("auto-clean-minutes", 10);
        if (minutes <= 0) return;
        long ticks = minutes * 60L * 20L;

        Bukkit.getGlobalRegionScheduler().runAtFixedRate(this, task -> cleanEntitiesFoliaSafe(null), ticks, ticks);
    }

    public void cleanEntitiesFoliaSafe(CommandSender reporter) {
        AtomicInteger removedCount = new AtomicInteger(0);
        List<Entity> candidates = new ArrayList<>();

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity instanceof Item || entity instanceof AbstractArrow || entity instanceof ExperienceOrb) {
                    candidates.add(entity);
                }
            }
        }

        if (candidates.isEmpty()) {
            if (reporter != null) sendReport(reporter, 0);
            return;
        }

        AtomicInteger pending = new AtomicInteger(candidates.size());

        for (Entity entity : candidates) {
            entity.getScheduler().run(this, task -> {
                try {
                    if (entity.isValid()) {
                        if (entity instanceof Item item) {
                            Material type = item.getItemStack().getType();
                            if (!protectedItems.contains(type) && !type.name().endsWith("SHULKER_BOX") && item.getTicksLived() > 200) {
                                item.remove();
                                removedCount.incrementAndGet();
                            }
                        } else if (entity instanceof AbstractArrow arrow && arrow.isInBlock()) {
                            arrow.remove();
                            removedCount.incrementAndGet();
                        } else if (entity instanceof ExperienceOrb orb && orb.getTicksLived() > 600) {
                            orb.remove();
                            removedCount.incrementAndGet();
                        }
                    }
                } finally {
                    if (pending.decrementAndGet() == 0 && reporter != null) {
                        sendReport(reporter, removedCount.get());
                    }
                }
            }, () -> {
                if (pending.decrementAndGet() == 0 && reporter != null) {
                    sendReport(reporter, removedCount.get());
                }
            });
        }
    }

    private void sendReport(CommandSender sender, int removed) {
        long usedMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576L;
        long maxMb = Runtime.getRuntime().maxMemory() / 1048576L;
        sender.sendMessage("§b§l[CosmoRam v1.1.0] §fОчищено мусора: §e" + removed + " §8| §7ОЗУ JVM: §a" + usedMb + "MB / " + maxMb + "MB");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("ram")) return false;
        if (!sender.hasPermission("cosmoram.admin")) return true;

        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage("§b§l[CosmoRam] §fКонфигурация перезагружена!");
            return true;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("interval")) {
            try {
                long mins = Math.max(0, Long.parseLong(args[1]));
                getConfig().set("auto-clean-minutes", mins);
                saveConfig();
                sender.sendMessage("§b§l[CosmoRam] §fИнтервал автоочистки установлен на §e" + mins + " мин. §7(применится после перезапуска)");
            } catch (NumberFormatException e) {
                sender.sendMessage("§cУкажите число минут (0 = отключить).");
            }
            return true;
        }

        cleanEntitiesFoliaSafe(sender);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("cosmoram.admin")) return Collections.emptyList();
        if (args.length == 1) return List.of("clean", "interval", "reload");
        if (args.length == 2 && args[0].equalsIgnoreCase("interval")) return List.of("5", "10", "15", "30", "0");
        return Collections.emptyList();
    }
}
