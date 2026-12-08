package ru.cosmo.ram;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class CosmoRamPlugin extends JavaPlugin implements Listener {

    private final DateTimeFormatter timeFormat = DateTimeFormatter.ofPattern("HH:mm");
    private final Map<UUID, Long> lastCombat = new HashMap<>();
    private String lastTriggeredMinute = "";
    private LocalTime targetRestartTime = null;
    private boolean warnSent = false;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("CosmoRam v1.0 успешно запущен! Ядро памяти и Умный Рестарт активны.");

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!getConfig().getBoolean("smart-restart.enabled", true)) return;

            LocalTime nowTime = LocalTime.now();
            String nowStr = nowTime.format(timeFormat);
            String cfgWarn = getConfig().getString("smart-restart.warn-time", "03:59");
            String cfgRestart = getConfig().getString("smart-restart.restart-time", "04:00");

            if (nowStr.equals(cfgWarn) && !warnSent && targetRestartTime == null) {
                if (isCriticalSituation()) {
                    int delay = getConfig().getInt("smart-restart.delay-minutes", 5);
                    targetRestartTime = nowTime.plusMinutes(delay);
                    Bukkit.broadcastMessage(color(getConfig().getString("smart-restart.delayed-message",
                            "&e&l[УМНЫЙ РЕСТАРТ] &fПерезагрузка отложена: в мире идёт бой!")));
                } else {
                    warnSent = true;
                    Bukkit.broadcastMessage(color(getConfig().getString("smart-restart.warn-message",
                            "&4&l[СЕРВЕР] &fПлановая перезагрузка через &c1 минуту&f!")));
                }
            }

            boolean isTimeToRestart = (targetRestartTime == null && nowStr.equals(cfgRestart))
                    || (targetRestartTime != null && !nowTime.isBefore(targetRestartTime));

            if (isTimeToRestart && !nowStr.equals(lastTriggeredMinute)) {
                if (isCriticalSituation()) {
                    int delay = getConfig().getInt("smart-restart.delay-minutes", 5);
                    targetRestartTime = nowTime.plusMinutes(delay);
                    warnSent = false;
                    lastTriggeredMinute = nowStr;
                    Bukkit.broadcastMessage(color(getConfig().getString("smart-restart.delayed-message",
                            "&e&l[УМНЫЙ РЕСТАРТ] &fПерезагрузка отложена: в мире идёт бой!")));
                    return;
                }

                lastTriggeredMinute = nowStr;
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "save-all");
                Bukkit.getScheduler().runTaskLater(this, () ->
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "restart"), 40L);
            }
        }, 100L, 200L);
    }

    @EventHandler
    public void onPlayerDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            lastCombat.put(player.getUniqueId(), System.currentTimeMillis());
        }
    }

    private boolean isCriticalSituation() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return false;

        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Long lastHit = lastCombat.get(p.getUniqueId());
            if (lastHit != null && (now - lastHit) < 30000L) {
                return true;
            }
            if (p.isGliding() || p.getFireTicks() > 0) {
                return true;
            }
            for (Entity nearby : p.getNearbyEntities(60, 60, 60)) {
                if (nearby instanceof EnderDragon || nearby instanceof Wither || nearby instanceof Warden) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("ram")) return false;
        if (!sender.hasPermission("cosmoram.admin")) {
            sender.sendMessage(color("&cУ вас нет прав на эту команду."));
            return true;
        }

        Runtime rt = Runtime.getRuntime();
        long beforeMb = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        int removedEntities = 0;

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity instanceof Item || entity instanceof Arrow || entity instanceof ExperienceOrb) {
                    entity.remove();
                    removedEntities++;
                }
            }
        }

        System.gc();

        final int finalRemoved = removedEntities;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            long afterMb = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
            long maxMb = rt.maxMemory() / 1048576L;
            long savedMb = Math.max(0, beforeMb - afterMb);
            double tps = Math.min(20.0, Bukkit.getTPS()[0]);
            String prefix = color(getConfig().getString("prefix", "&b&l[CosmoRam] &f"));

            sender.sendMessage(color("&8&m----------------------------------------"));
            sender.sendMessage(prefix + color("&fОчистка памяти завершена!"));
            sender.sendMessage(color("&7• Удалено мусора/стрел/сфер: &e" + finalRemoved));
            sender.sendMessage(color("&7• Освобождено ОЗУ: &a+" + savedMb + " МБ"));
            sender.sendMessage(color(String.format("&7• Занято Java: &e%d МБ &7/ &a%d МБ &8| &7TPS: &a%.1f", afterMb, maxMb, tps)));
            sender.sendMessage(color("&8&m----------------------------------------"));
        }, 10L);

        return true;
    }

    public String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
