package dev.furkan.charmwar;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;
import org.bukkit.NamespacedKey;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class CharmWarPlugin extends org.bukkit.plugin.java.JavaPlugin implements Listener, CommandExecutor {

    private NamespacedKey charmKey;
    private NamespacedKey menuCharmKey;
    private NamespacedKey flightUsesKey;

    private File dataFile;
    private YamlConfiguration data;

    private final Map<UUID, Charm> selectedCharms = new HashMap<>();
    private final Map<UUID, Integer> flightUses = new HashMap<>();
    private final Map<UUID, Integer> killCounts = new HashMap<>();
    private final Map<UUID, String> playerNames = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();

    private final Map<UUID, TeleportAnchor> teleportAnchors = new HashMap<>();
    private final Map<UUID, BukkitTask> teleportTasks = new HashMap<>();
    private final Map<UUID, FrozenState> frozenPlayers = new HashMap<>();

    private BukkitTask startTask;
    private boolean matchStarted;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        charmKey = new NamespacedKey(this, "charm_id");
        menuCharmKey = new NamespacedKey(this, "menu_charm_id");
        flightUsesKey = new NamespacedKey(this, "flight_uses");

        loadData();
        getServer().getPluginManager().registerEvents(this, this);

        registerCommand("charmshop");
        registerCommand("charmclear");
        registerCommand("start");

        getLogger().info("CharmWar etkin. Hedef: Spigot 26.2 / Java 25+. ");
    }

    @Override
    public void onDisable() {
        if (startTask != null) startTask.cancel();
        for (BukkitTask task : teleportTasks.values()) task.cancel();
        teleportTasks.clear();
        teleportAnchors.clear();

        for (UUID uuid : new ArrayList<>(frozenPlayers.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) finishFreeze(player);
        }
        saveData();
    }

    private void registerCommand(String name) {
        if (getCommand(name) != null) {
            getCommand(name).setExecutor(this);
        } else {
            getLogger().severe("plugin.yml icinde '" + name + "' komutu bulunamadi!");
        }
    }

    // ---------------------------------------------------------------------
    // Komutlar
    // ---------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String commandName = command.getName().toLowerCase();

        if (!sender.hasPermission("charmwar.admin")) {
            sender.sendMessage(color("&cBu komutu kullanmak icin yetkin yok."));
            return true;
        }

        switch (commandName) {
            case "charmshop" -> {
                int opened = 0;
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (selectedCharms.containsKey(player.getUniqueId())) {
                        player.sendMessage(color("&8[&dTilsim&8] &7Zaten bir carm sectin. Yeniden secmek icin yoneticinin &e/charmclear &7komutunu kullanmasi gerekiyor."));
                        continue;
                    }
                    openCharmMenu(player);
                    opened++;
                }
                sender.sendMessage(color("&aCarm secim menusu " + opened + " oyuncuya acildi."));
                return true;
            }
            case "charmclear" -> {
                clearAllCharms();
                sender.sendMessage(color("&aTum oyuncularin sadece ozel carmlari silindi. Secim haklari yenilendi."));
                return true;
            }
            case "start" -> {
                beginMatchCountdown(sender);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private void clearAllCharms() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeCharmItems(player);
            player.closeInventory();
            player.sendMessage(color("&8[&dTilsim&8] &cCarm secimin sifirlandi. Yeni bir carm secmek icin menu acilinca secim yapabilirsin."));
        }

        for (BukkitTask task : teleportTasks.values()) task.cancel();
        teleportTasks.clear();
        teleportAnchors.clear();

        selectedCharms.clear();
        flightUses.clear();
        cooldowns.clear();
        saveData();
    }

    // ---------------------------------------------------------------------
    // Buyulu secim menusu
    // ---------------------------------------------------------------------

    private void openCharmMenu(Player player) {
        CharmMenuHolder holder = new CharmMenuHolder();
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                color("&5&l✦ TILSIM SECIMI ✦")
        );
        holder.setInventory(inventory);

        ItemStack filler = new ItemStack(Material.PURPLE_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.setDisplayName(color("&5✦"));
            fillerMeta.setLore(List.of(color("&8Kadim gucler")));
            filler.setItemMeta(fillerMeta);
        }
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }

        for (Charm charm : Charm.values()) {
            inventory.setItem(charm.menuSlot(), createMenuIcon(charm));
        }

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta infoMeta = info.getItemMeta();
        if (infoMeta != null) {
            infoMeta.setDisplayName(color("&e&lSecim Bilgisi"));
            infoMeta.setLore(List.of(
                    color("&7Yalnizca &e1 adet&7 carm secebilirsin."),
                    color("&7Bir carm sectiginde bu menu kapanir."),
                    color("&7Secimi yenilemek icin yonetici &e/charmclear &7kullanir."),
                    color("&8Bir carmi incelemek icin uzerine tikla.")
            ));
            info.setItemMeta(infoMeta);
        }
        inventory.setItem(22, info);

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
    }

    private ItemStack createMenuIcon(Charm charm) {
        ItemStack item = new ItemStack(charm.material());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color("&d&l✦ " + charm.displayName()));
            List<String> lore = new ArrayList<>();
            for (String line : charm.description()) lore.add(color(line));
            lore.add(color(" "));
            lore.add(color("&aTiklayarak sec"));
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(menuCharmKey, PersistentDataType.STRING, charm.id());
            addMagicGlint(meta);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createCharmItem(Charm charm, UUID owner) {
        ItemStack item = new ItemStack(charm.material());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.setDisplayName(color("&d&l✦ " + charm.displayName()));
        List<String> lore = new ArrayList<>();
        for (String line : charm.description()) lore.add(color(line));
        lore.add(color(" "));
        if (charm == Charm.FLIGHT) {
            int uses = flightUses.getOrDefault(owner, getConfig().getInt("flight.maximum-uses", 3));
            lore.add(color("&7Kalan kullanim: &b" + uses + "/" + getConfig().getInt("flight.maximum-uses", 3)));
        } else {
            lore.add(color("&aSag tikla kullan"));
        }
        lore.add(color("&8Kula Savasi - Ozel Carm"));
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(charmKey, PersistentDataType.STRING, charm.id());
        if (charm == Charm.FLIGHT) {
            meta.getPersistentDataContainer().set(flightUsesKey, PersistentDataType.INTEGER, flightUses.getOrDefault(owner, 3));
        }
        addMagicGlint(meta);
        item.setItemMeta(meta);
        return item;
    }

    private void addMagicGlint(ItemMeta meta) {
        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);
        meta.setUnbreakable(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof CharmMenuHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;
            if (event.getClickedInventory() != top) return;

            Charm charm = Charm.byMenuSlot(event.getSlot());
            if (charm != null) chooseCharm(player, charm);
            return;
        }

        if (!(event.getWhoClicked() instanceof Player)) return;
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean currentIsCharm = isCharmItem(current);
        boolean cursorIsCharm = isCharmItem(cursor);
        if (!currentIsCharm && !cursorIsCharm) return;

        // Tilsimlar sandiga/ender sandigina aktarilamaz, yere atilamaz ve offhand'e tasinamaz.
        if (event.getClickedInventory() != null && event.getClickedInventory() != event.getWhoClicked().getInventory()) {
            event.setCancelled(true);
        }
        if (event.isShiftClick() || event.getClick() == ClickType.NUMBER_KEY || event.getClick() == ClickType.SWAP_OFFHAND) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!isCharmItem(event.getOldCursor())) return;
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void chooseCharm(Player player, Charm charm) {
        UUID uuid = player.getUniqueId();
        if (selectedCharms.containsKey(uuid)) {
            player.sendMessage(color("&cZaten bir carm sectin. Secimini degistirmek icin yoneticinin /charmclear kullanmasi gerekiyor."));
            player.closeInventory();
            return;
        }
        if (player.getInventory().firstEmpty() == -1) {
            player.sendMessage(color("&cEnvanterinde bos yer yok. Bir slot bosalt ve tekrar sec."));
            return;
        }

        selectedCharms.put(uuid, charm);
        if (charm == Charm.FLIGHT) {
            flightUses.put(uuid, getConfig().getInt("flight.maximum-uses", 3));
        }
        ItemStack charmItem = createCharmItem(charm, uuid);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(charmItem);
        if (!leftovers.isEmpty()) {
            selectedCharms.remove(uuid);
            flightUses.remove(uuid);
            player.sendMessage(color("&cCarm envanterine eklenemedi. Bos yer acip tekrar dene."));
            return;
        }

        player.closeInventory();
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
        player.sendMessage(color("&8[&dTilsim&8] &aSectigin carm: &d" + charm.displayName()));
        player.sendMessage(color("&7Carmi etkinlestirmek icin eline alip &fsag tikla&7."));
        saveData();
    }

    // ---------------------------------------------------------------------
    // Carm kullanimi
    // ---------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() == null || event.getHand().name().equals("OFF_HAND")) return;
        ItemStack item = event.getItem();
        Charm charm = getCharmFromItem(item);
        if (charm == null) return;

        event.setCancelled(true);
        if (!event.getAction().name().startsWith("RIGHT_CLICK")) return;

        Player player = event.getPlayer();
        if (isFrozen(player)) {
            player.sendMessage(color("&bDonmusken carm kullanamazsin."));
            return;
        }
        if (charm == Charm.ICE_SEAL) {
            player.sendMessage(color("&bBuz Muhru icin bir oyuncuya dogrudan sag tikla."));
            return;
        }
        useCharm(player, charm);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == null || event.getHand().name().equals("OFF_HAND")) return;
        Player user = event.getPlayer();
        if (isFrozen(user)) {
            event.setCancelled(true);
            return;
        }

        Charm charm = getCharmFromItem(user.getInventory().getItemInMainHand());
        if (charm != Charm.ICE_SEAL) return;
        event.setCancelled(true);

        if (!(event.getRightClicked() instanceof Player target)) {
            user.sendMessage(color("&cBuz Muhru yalnizca oyunculara uygulanabilir."));
            return;
        }
        if (target.equals(user)) return;
        if (!isEnemy(user, target)) {
            user.sendMessage(color("&cTakim arkadasina Buz Muhru kullanamazsin."));
            return;
        }
        if (isFrozen(target)) {
            user.sendMessage(color("&eBu oyuncu zaten donmus durumda."));
            return;
        }
        if (!tryCooldown(user, Charm.ICE_SEAL, getConfig().getInt("ice-seal.cooldown-seconds", 180))) return;

        freezePlayer(target, getConfig().getInt("ice-seal.duration-seconds", 5));
        user.playSound(user.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 0.7f);
        user.sendMessage(color("&b" + target.getName() + " &75 saniyeligine donduruldu."));
        target.sendMessage(color("&bBuz Muhru! &75 saniye boyunca hareket edemez veya bakis yonunu degistiremezsin."));
    }

    private void useCharm(Player player, Charm charm) {
        switch (charm) {
            case FLIGHT -> useFlight(player);
            case RABBIT -> useRabbit(player);
            case FIRE_SHIELD -> useFireShield(player);
            case SLAM -> useSlam(player);
            case ICE_SEAL -> player.sendMessage(color("&bBuz Muhru icin bir oyuncuya sag tikla."));
            case TELEPORT -> useTeleport(player);
        }
    }

    private void useFlight(Player player) {
        UUID uuid = player.getUniqueId();
        int uses = flightUses.getOrDefault(uuid, getConfig().getInt("flight.maximum-uses", 3));
        if (uses <= 0) {
            removeCharmItems(player);
            player.sendMessage(color("&cUcus carminin tum kullanimlari bitti."));
            return;
        }

        double launch = getConfig().getDouble("flight.vertical-velocity", 1.27);
        Vector velocity = player.getVelocity();
        player.setVelocity(new Vector(velocity.getX(), Math.max(velocity.getY(), launch), velocity.getZ()));
        player.setFallDistance(0.0f);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().clone().add(0, 0.3, 0), 18, 0.45, 0.25, 0.45, 0.03);
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().clone().add(0, 0.4, 0), 8, 0.25, 0.25, 0.25, 0.02);
        player.playSound(player.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.9f, 1.3f);

        uses--;
        flightUses.put(uuid, uses);
        if (uses <= 0) {
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            player.sendMessage(color("&bUcus &7son kez kullanildi. &cTilsim tukendi."));
        } else {
            player.getInventory().setItemInMainHand(createCharmItem(Charm.FLIGHT, uuid));
            player.sendMessage(color("&bUcus &7kullanildi. Kalan hak: &e" + uses));
        }
        saveData();
    }

    private void useRabbit(Player player) {
        if (!tryCooldown(player, Charm.RABBIT, getConfig().getInt("rabbit.cooldown-seconds", 180))) return;
        int duration = getConfig().getInt("rabbit.duration-seconds", 20) * 20;
        int amplifier = getConfig().getInt("rabbit.jump-amplifier", 1);
        player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, duration, amplifier, true, true, true));
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 22, 0.5, 0.6, 0.5, 0.02);
        player.playSound(player.getLocation(), Sound.ENTITY_RABBIT_JUMP, 1.0f, 1.2f);
        player.sendMessage(color("&aTavşan Çarmı etkin! &720 saniye boyunca Ziplama II."));
    }

    private void useFireShield(Player player) {
        if (!tryCooldown(player, Charm.FIRE_SHIELD, getConfig().getInt("fire-shield.cooldown-seconds", 300))) return;
        Location center = player.getLocation().clone();
        int animationTicks = Math.max(4, getConfig().getInt("fire-shield.animation-ticks", 12));
        player.playSound(center, Sound.ITEM_FIRECHARGE_USE, 1.0f, 0.8f);

        new org.bukkit.scheduler.BukkitRunnable() {
            private int tick;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }
                tick++;
                double radius = 0.35 + (2.15 * tick / animationTicks);
                spawnRing(center, radius, Particle.FLAME, 36, 0.25);
                spawnRing(center, radius * 0.88, Particle.FLAME, 36, 1.1);
                if (tick >= animationTicks) {
                    applyFireShield(player, center);
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 1L);

        player.sendMessage(color("&6Ateş Kalkani &7genisliyor!"));
    }

    private void applyFireShield(Player caster, Location center) {
        double half = getConfig().getDouble("fire-shield.area-half-size", 2.5);
        double vertical = getConfig().getDouble("fire-shield.vertical-half-size", 3.0);
        double damage = getConfig().getDouble("fire-shield.damage", 10.0);
        int fireTicks = getConfig().getInt("fire-shield.fire-ticks", 80);
        double knockback = getConfig().getDouble("fire-shield.knockback", 1.85);

        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(caster) || !isEnemy(caster, target)) continue;
            if (!insideSquare(target.getLocation(), center, half, vertical)) continue;

            target.damage(damage, caster);
            if (!target.isDead()) {
                target.setFireTicks(Math.max(target.getFireTicks(), fireTicks));
                Vector direction = target.getLocation().toVector().subtract(center.toVector()).setY(0);
                if (direction.lengthSquared() < 0.0001) {
                    direction = caster.getLocation().getDirection().setY(0);
                }
                if (direction.lengthSquared() < 0.0001) direction = new Vector(1, 0, 0);
                direction.normalize().multiply(knockback).setY(0.34);
                target.setVelocity(direction);
                target.getWorld().spawnParticle(Particle.FLAME, target.getLocation().add(0, 1, 0), 24, 0.35, 0.55, 0.35, 0.04);
            }
        }
        center.getWorld().spawnParticle(Particle.LAVA, center.clone().add(0, 0.5, 0), 18, 2.2, 0.2, 2.2, 0.0);
        caster.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);
    }

    private void useSlam(Player player) {
        if (!tryCooldown(player, Charm.SLAM, getConfig().getInt("slam.cooldown-seconds", 180))) return;
        Location center = player.getLocation().clone();
        int animationTicks = Math.max(4, getConfig().getInt("slam.animation-ticks", 12));
        player.playSound(center, Sound.BLOCK_SLIME_BLOCK_PLACE, 1.0f, 0.75f);

        new org.bukkit.scheduler.BukkitRunnable() {
            private int tick;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }
                tick++;
                double radius = 0.35 + (2.15 * tick / animationTicks);
                spawnSlimeRing(center, radius, tick);
                if (tick >= animationTicks) {
                    applySlam(player, center);
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 1L);

        player.sendMessage(color("&aZiplatma &7alanı olusuyor!"));
    }

    private void applySlam(Player caster, Location center) {
        double half = getConfig().getDouble("slam.area-half-size", 2.5);
        double vertical = getConfig().getDouble("slam.vertical-half-size", 3.0);
        double launch = getConfig().getDouble("slam.launch-velocity", 2.9);

        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(caster) || !isEnemy(caster, target)) continue;
            if (!insideSquare(target.getLocation(), center, half, vertical)) continue;

            Vector old = target.getVelocity();
            target.setVelocity(new Vector(old.getX() * 0.25, launch, old.getZ() * 0.25));
            target.setFallDistance(0.0f);
            target.getWorld().spawnParticle(Particle.ITEM_SLIME, target.getLocation().clone().add(0, 0.7, 0), 28, 0.45, 0.55, 0.45, 0.0);
            target.playSound(target.getLocation(), Sound.ENTITY_SLIME_JUMP, 1.0f, 1.1f);
        }
        center.getWorld().spawnParticle(Particle.ITEM_SLIME, center.clone().add(0, 0.25, 0), 60, 2.2, 0.3, 2.2, 0.0);
        caster.playSound(center, Sound.BLOCK_SLIME_BLOCK_FALL, 1.0f, 1.0f);
    }

    private void spawnSlimeRing(Location center, double radius, int tick) {
        World world = center.getWorld();
        if (world == null) return;
        int points = 36;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i / points) + tick * 0.12;
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            double y = 0.22 + Math.sin(angle * 3 + tick * 0.4) * 0.14;
            world.spawnParticle(Particle.ITEM_SLIME, center.clone().add(x, y, z), 1, 0, 0, 0);
            if (i % 3 == 0) {
                world.spawnParticle(Particle.HAPPY_VILLAGER, center.clone().add(x * 0.8, y + 0.35, z * 0.8), 1, 0, 0, 0, 0);
            }
        }
    }

    private void useTeleport(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        TeleportAnchor anchor = teleportAnchors.get(uuid);
        long window = getConfig().getLong("teleport.return-window-seconds", 30) * 1000L;

        if (anchor == null || now > anchor.expiresAt) {
            cancelTeleportTask(uuid);
            Location origin = player.getLocation().clone();
            teleportAnchors.put(uuid, new TeleportAnchor(origin, now + window));
            startTeleportMarker(player, origin);
            player.playSound(origin, Sound.BLOCK_BEACON_ACTIVATE, 0.75f, 1.5f);
            player.sendMessage(color("&dIşınlanma noktasi isaretlendi! &7" + (window / 1000L) + " saniye icinde tekrar sag tikla."));
            return;
        }

        cancelTeleportTask(uuid);
        teleportAnchors.remove(uuid);
        Location destination = anchor.location.clone();
        player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 35, 0.45, 0.7, 0.45, 0.15);
        player.teleport(destination);
        destination.getWorld().spawnParticle(Particle.PORTAL, destination.clone().add(0, 1, 0), 45, 0.5, 0.8, 0.5, 0.18);
        destination.getWorld().spawnParticle(Particle.END_ROD, destination.clone().add(0, 1, 0), 18, 0.35, 0.7, 0.35, 0.03);
        player.playSound(destination, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
        player.sendMessage(color("&dİşaretlediğin ilk konuma geri döndün!"));
    }

    private void startTeleportMarker(Player player, Location origin) {
        UUID uuid = player.getUniqueId();
        final int[] tick = {0};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            TeleportAnchor current = teleportAnchors.get(uuid);
            if (!player.isOnline() || current == null || System.currentTimeMillis() >= current.expiresAt) {
                cancelTeleportTask(uuid);
                teleportAnchors.remove(uuid);
                if (player.isOnline()) {
                    player.sendMessage(color("&7Isinlanma isaretinin suresi doldu."));
                }
                return;
            }
            tick[0]++;
            World world = origin.getWorld();
            if (world == null) return;
            double angle = tick[0] * 0.22;
            for (int i = 0; i < 7; i++) {
                double a = angle + (Math.PI * 2 * i / 7.0);
                double r = 0.34 + 0.08 * Math.sin(angle + i);
                Location particle = origin.clone().add(Math.cos(a) * r, 0.65 + 0.1 * Math.sin(angle * 1.4 + i), Math.sin(a) * r);
                world.spawnParticle(Particle.PORTAL, particle, 1, 0, 0, 0, 0.01);
            }
            if (tick[0] % 5 == 0) {
                world.spawnParticle(Particle.END_ROD, origin.clone().add(0, 0.2, 0), 1, 0.08, 0.12, 0.08, 0.01);
            }
        }, 0L, 3L);
        teleportTasks.put(uuid, task);
    }

    private void cancelTeleportTask(UUID uuid) {
        BukkitTask old = teleportTasks.remove(uuid);
        if (old != null) old.cancel();
    }

    // ---------------------------------------------------------------------
    // Donma efekti (hareket + kamera yonu kilidi)
    // ---------------------------------------------------------------------

    private void freezePlayer(Player target, int seconds) {
        UUID uuid = target.getUniqueId();
        Location lock = target.getLocation().clone();
        PotionEffect previousSlowness = target.getPotionEffect(PotionEffectType.SLOWNESS);
        FrozenState state = new FrozenState(lock, target.getFreezeTicks(), previousSlowness);
        frozenPlayers.put(uuid, state);

        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, seconds * 20 + 20, 10, true, false, false));
        target.setFreezeTicks(target.getMaxFreezeTicks());
        target.getWorld().spawnParticle(Particle.SNOWFLAKE, target.getLocation().add(0, 1, 0), 35, 0.45, 0.7, 0.45, 0.02);

        state.task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online == null || !online.isOnline() || !frozenPlayers.containsKey(uuid)) {
                if (online != null) finishFreeze(online);
                else frozenPlayers.remove(uuid);
                return;
            }
            state.elapsedTicks++;
            online.setFreezeTicks(online.getMaxFreezeTicks());
            online.getWorld().spawnParticle(Particle.SNOWFLAKE, online.getLocation().clone().add(0, 1, 0), 5, 0.28, 0.5, 0.28, 0.01);
            if (state.elapsedTicks >= seconds * 20) finishFreeze(online);
        }, 1L, 1L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFrozenMove(PlayerMoveEvent event) {
        FrozenState state = frozenPlayers.get(event.getPlayer().getUniqueId());
        if (state == null || event.getTo() == null) return;
        Location to = event.getTo();
        Location lock = state.lockedLocation;
        boolean positionChanged = Math.abs(to.getX() - lock.getX()) > 0.001
                || Math.abs(to.getY() - lock.getY()) > 0.001
                || Math.abs(to.getZ() - lock.getZ()) > 0.001;
        boolean rotationChanged = Math.abs(to.getYaw() - lock.getYaw()) > 0.1f
                || Math.abs(to.getPitch() - lock.getPitch()) > 0.1f;
        if (positionChanged || rotationChanged) {
            event.setTo(lock.clone());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFrozenInteract(PlayerInteractEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFrozenAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && isFrozen(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFrozenEntityInteract(PlayerInteractEntityEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFrozenProjectileLaunch(ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player && isFrozen(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFreezeDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && isFrozen(player)
                && event.getCause() == EntityDamageEvent.DamageCause.FREEZE) {
            event.setCancelled(true);
        }
    }

    private boolean isFrozen(Player player) {
        return frozenPlayers.containsKey(player.getUniqueId());
    }

    private void finishFreeze(Player player) {
        FrozenState state = frozenPlayers.remove(player.getUniqueId());
        if (state == null) return;
        if (state.task != null) state.task.cancel();
        player.setFreezeTicks(state.previousFreezeTicks);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        if (state.previousSlowness != null) player.addPotionEffect(state.previousSlowness);
        if (player.isOnline()) {
            player.playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.6f, 1.4f);
            player.sendMessage(color("&bBuz Muhru etkisi sona erdi."));
        }
    }

    // ---------------------------------------------------------------------
    // Oyun baslatma + oldurme tablosu
    // ---------------------------------------------------------------------

    private void beginMatchCountdown(CommandSender sender) {
        if (startTask != null) startTask.cancel();
        matchStarted = false;
        for (UUID uuid : new HashSet<>(killCounts.keySet())) killCounts.put(uuid, 0);
        for (Player player : Bukkit.getOnlinePlayers()) {
            killCounts.put(player.getUniqueId(), 0);
            playerNames.put(player.getUniqueId(), player.getName());
        }
        saveData();

        int seconds = Math.max(1, getConfig().getInt("start.countdown-seconds", 3));
        final int[] remaining = {seconds};
        startTask = Bukkit.getScheduler().runTaskTimer(this, new Runnable() {
            @Override
            public void run() {
                if (remaining[0] > 0) {
                    String number = String.valueOf(remaining[0]);
                    for (Player player : Bukkit.getOnlinePlayers()) {
                        player.sendTitle(color("&e&l" + number), color("&7Hazir ol!"), 0, 18, 2);
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 0.8f + (0.15f * (seconds - remaining[0])));
                        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1.1, 0), 12, 0.45, 0.55, 0.45, 0.02);
                    }
                    remaining[0]--;
                    return;
                }

                matchStarted = true;
                for (Player player : Bukkit.getOnlinePlayers()) {
                    player.sendTitle(color("&6&l✦ OYUN BASLADI! ✦"), color("&fRakiplerini yen ve puan topla!"), 5, 55, 15);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.1f);
                    player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1, 0), 55, 1.2, 1.0, 1.2, 0.05);
                    player.getWorld().spawnParticle(Particle.FLAME, player.getLocation().add(0, 0.6, 0), 30, 0.9, 0.5, 0.9, 0.02);
                }
                updateAllScoreboards();
                sender.sendMessage(color("&aOyun basladi. Oldurme tablosu aktif."));
                startTask.cancel();
                startTask = null;
            }
        }, 0L, 20L);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        // Carm esyalari olumde yere dusmez; secilen oyuncuya yeniden dogunca geri verilir.
        event.getDrops().removeIf(this::isCharmItem);

        if (isFrozen(victim)) finishFreeze(victim);
        if (killer != null && !killer.equals(victim) && matchStarted) {
            UUID killerId = killer.getUniqueId();
            killCounts.put(killerId, killCounts.getOrDefault(killerId, 0) + 1);
            playerNames.put(killerId, killer.getName());
            saveData();
            Bukkit.getScheduler().runTask(this, this::updateAllScoreboards);
            killer.sendMessage(color("&6+1 puan! &7Toplam oldurme: &e" + killCounts.get(killerId)));
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> syncSelectedCharm(player), 1L);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        playerNames.put(player.getUniqueId(), player.getName());
        Bukkit.getScheduler().runTaskLater(this, () -> {
            syncSelectedCharm(player);
            if (matchStarted) updateAllScoreboards();
        }, 1L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cancelTeleportTask(uuid);
        teleportAnchors.remove(uuid);
        if (isFrozen(event.getPlayer())) finishFreeze(event.getPlayer());
        saveData();
    }

    private void updateAllScoreboards() {
        if (!matchStarted) return;
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;

        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort(Comparator
                .comparingInt((Player player) -> killCounts.getOrDefault(player.getUniqueId(), 0)).reversed()
                .thenComparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        if (players.size() > 15) players = new ArrayList<>(players.subList(0, 15));

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Scoreboard board = manager.getNewScoreboard();
            copyMainTeams(manager.getMainScoreboard(), board);
            Objective objective = board.registerNewObjective(
                    "charmkills",
                    Criteria.DUMMY,
                    color(getConfig().getString("start.scoreboard-title", "&6&lKULA SAVASI"))
            );
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);

            for (int index = 0; index < players.size(); index++) {
                Player target = players.get(index);
                objective.getScore(target.getName()).setScore(killCounts.getOrDefault(target.getUniqueId(), 0));
            }
            viewer.setScoreboard(board);
        }
    }

    private void copyMainTeams(Scoreboard source, Scoreboard destination) {
        for (Team sourceTeam : source.getTeams()) {
            try {
                Team team = destination.registerNewTeam(sourceTeam.getName());
                team.setDisplayName(sourceTeam.getDisplayName());
                team.setPrefix(sourceTeam.getPrefix());
                team.setSuffix(sourceTeam.getSuffix());
                team.setColor(sourceTeam.getColor());
                team.setAllowFriendlyFire(sourceTeam.allowFriendlyFire());
                team.setCanSeeFriendlyInvisibles(sourceTeam.canSeeFriendlyInvisibles());
                team.setNameTagVisibility(sourceTeam.getNameTagVisibility());
                for (String entry : sourceTeam.getEntries()) team.addEntry(entry);
            } catch (IllegalArgumentException ignored) {
                // Bozuk/uyumsuz bir takim kaydi skor tablosunu engellemesin.
            }
        }
    }

    // ---------------------------------------------------------------------
    // Envanter / esya guvenligi ve secili carmi koruma
    // ---------------------------------------------------------------------

    @EventHandler
    public void onCharmDrop(PlayerDropItemEvent event) {
        if (isCharmItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(color("&cOzel carmlar yere atilamaz."));
        }
    }

    private void syncSelectedCharm(Player player) {
        UUID uuid = player.getUniqueId();
        Charm selected = selectedCharms.get(uuid);
        if (selected == null) {
            removeCharmItems(player);
            return;
        }
        if (selected == Charm.FLIGHT && flightUses.getOrDefault(uuid, 0) <= 0) {
            removeCharmItems(player);
            return;
        }
        if (!containsCharm(player.getInventory(), selected)) {
            ItemStack item = createCharmItem(selected, uuid);
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            for (ItemStack leftover : leftovers.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }
    }

    private boolean containsCharm(PlayerInventory inventory, Charm charm) {
        for (ItemStack item : inventory.getContents()) {
            if (getCharmFromItem(item) == charm) return true;
        }
        return false;
    }

    private void removeCharmItems(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isCharmItem(contents[i])) inventory.setItem(i, null);
        }
        if (isCharmItem(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    private boolean isCharmItem(ItemStack item) {
        return getCharmFromItem(item) != null;
    }

    private Charm getCharmFromItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return null;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return Charm.byId(pdc.get(charmKey, PersistentDataType.STRING));
    }

    // ---------------------------------------------------------------------
    // Ortak yardimci fonksiyonlar
    // ---------------------------------------------------------------------

    private boolean tryCooldown(Player player, Charm charm, int seconds) {
        String key = player.getUniqueId() + "|" + charm.id();
        long now = System.currentTimeMillis();
        long until = cooldowns.getOrDefault(key, 0L);
        if (until > now) {
            long left = (until - now + 999L) / 1000L;
            player.sendMessage(color("&cBu carm yeniden kullanilamaz. Kalan sure: &e" + formatTime(left)));
            return false;
        }
        cooldowns.put(key, now + seconds * 1000L);
        saveData();
        return true;
    }

    private String formatTime(long seconds) {
        long minutes = seconds / 60;
        long remain = seconds % 60;
        if (minutes > 0) return minutes + " dk " + remain + " sn";
        return remain + " sn";
    }

    private boolean insideSquare(Location location, Location center, double half, double verticalHalf) {
        if (location.getWorld() == null || center.getWorld() == null || !location.getWorld().equals(center.getWorld())) return false;
        return Math.abs(location.getX() - center.getX()) <= half
                && Math.abs(location.getZ() - center.getZ()) <= half
                && Math.abs(location.getY() - center.getY()) <= verticalHalf;
    }

    private boolean isEnemy(Player source, Player target) {
        if (source.equals(target)) return false;
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        Team sourceTeam = main.getEntryTeam(source.getName());
        Team targetTeam = main.getEntryTeam(target.getName());
        return sourceTeam == null || targetTeam == null || !sourceTeam.equals(targetTeam);
    }

    private void spawnRing(Location center, double radius, Particle particle, int points, double yOffset) {
        World world = center.getWorld();
        if (world == null) return;
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2.0 * i / points;
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            world.spawnParticle(particle, center.clone().add(x, yOffset, z), 1, 0, 0, 0, 0);
        }
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    // ---------------------------------------------------------------------
    // Kalici veri
    // ---------------------------------------------------------------------

    private void loadData() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().warning("Eklenti veri klasoru olusturulamadi.");
        }
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);

        ConfigurationSection players = data.getConfigurationSection("players");
        if (players != null) {
            for (String key : players.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    String selectedId = players.getString(key + ".selected");
                    Charm selected = Charm.byId(selectedId);
                    if (selected != null) selectedCharms.put(uuid, selected);
                    killCounts.put(uuid, players.getInt(key + ".kills", 0));
                    String playerName = players.getString(key + ".name");
                    if (playerName != null) playerNames.put(uuid, playerName);
                    if (players.contains(key + ".flight-uses")) {
                        flightUses.put(uuid, players.getInt(key + ".flight-uses"));
                    } else if (selected == Charm.FLIGHT) {
                        flightUses.put(uuid, getConfig().getInt("flight.maximum-uses", 3));
                    }
                } catch (IllegalArgumentException ignored) {
                    getLogger().warning("Gecersiz oyuncu UUID kaydi atlandi: " + key);
                }
            }
        }

        ConfigurationSection cooldownSection = data.getConfigurationSection("cooldowns");
        if (cooldownSection != null) {
            for (String uuidText : cooldownSection.getKeys(false)) {
                ConfigurationSection perPlayer = cooldownSection.getConfigurationSection(uuidText);
                if (perPlayer == null) continue;
                for (String charmId : perPlayer.getKeys(false)) {
                    cooldowns.put(uuidText + "|" + charmId, perPlayer.getLong(charmId));
                }
            }
        }
    }

    private void saveData() {
        if (data == null || dataFile == null) return;
        data.set("players", null);
        data.set("cooldowns", null);

        Set<UUID> allPlayers = new HashSet<>();
        allPlayers.addAll(selectedCharms.keySet());
        allPlayers.addAll(flightUses.keySet());
        allPlayers.addAll(killCounts.keySet());
        allPlayers.addAll(playerNames.keySet());

        for (UUID uuid : allPlayers) {
            String path = "players." + uuid;
            Charm selected = selectedCharms.get(uuid);
            if (selected != null) data.set(path + ".selected", selected.id());
            if (flightUses.containsKey(uuid)) data.set(path + ".flight-uses", flightUses.get(uuid));
            if (killCounts.containsKey(uuid)) data.set(path + ".kills", killCounts.get(uuid));
            if (playerNames.containsKey(uuid)) data.set(path + ".name", playerNames.get(uuid));
        }

        for (Map.Entry<String, Long> entry : cooldowns.entrySet()) {
            String[] parts = entry.getKey().split("\\|", 2);
            if (parts.length == 2) data.set("cooldowns." + parts[0] + "." + parts[1], entry.getValue());
        }

        try {
            data.save(dataFile);
        } catch (IOException exception) {
            getLogger().severe("data.yml kaydedilemedi: " + exception.getMessage());
        }
    }

    private static final class TeleportAnchor {
        private final Location location;
        private final long expiresAt;

        private TeleportAnchor(Location location, long expiresAt) {
            this.location = location;
            this.expiresAt = expiresAt;
        }
    }

    private static final class FrozenState {
        private final Location lockedLocation;
        private final int previousFreezeTicks;
        private final PotionEffect previousSlowness;
        private int elapsedTicks;
        private BukkitTask task;

        private FrozenState(Location lockedLocation, int previousFreezeTicks, PotionEffect previousSlowness) {
            this.lockedLocation = lockedLocation;
            this.previousFreezeTicks = previousFreezeTicks;
            this.previousSlowness = previousSlowness;
        }
    }
}
