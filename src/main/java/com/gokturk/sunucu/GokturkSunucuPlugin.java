package com.gokturk.sunucu;

import me.clip.placeholderapi.PlaceholderAPI;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.user.User;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.RayTraceResult;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class GokturkSunucuPlugin extends JavaPlugin implements Listener, TabCompleter {

    private static final DecimalFormat MONEY_FORMAT = new DecimalFormat("#,##0.##");
    private static final String SELL_TITLE = "§8§l§m---§r §6§lSATIS MENUSU (/sell) §8§l§m---";
    private static final String KONT_INV_TITLE = "§c§lKont'a alındın";

    private LuckPerms luckPerms;
    private Economy economy;
    private boolean placeholderApiEnabled;

    private final Set<UUID> konttaOlanlar = new HashSet<>();
    private final Map<UUID, String> kontSebepleri = new HashMap<>();
    private final Map<UUID, Long> reachUyariCooldown = new HashMap<>();
    private boolean kontSohbetAcik = true;

    private final Map<Material, Double> fiyatListesi = new HashMap<>();
    private double maxReachMesafe = 4.25;
    private String shardPlaceholder = "%player_points%";
    private String takimPlaceholder = "";

    @Override
    public void onEnable() {
        setupDefaultConfig();
        loadConfigData();
        hookApis();

        Bukkit.getPluginManager().registerEvents(this, this);
        if (getCommand("kont") != null) {
            getCommand("kont").setTabCompleter(this);
        }
        if (getCommand("kontsohbet") != null) {
            getCommand("kontsohbet").setTabCompleter(this);
        }

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player online : Bukkit.getOnlinePlayers()) {
                updateScoreboardAndTab(online);
                if (konttaOlanlar.contains(online.getUniqueId())) {
                    online.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 1, false, false, false));
                }
            }
        }, 20L, 20L);
    }

    @Override
    public void onDisable() {
        saveConfig();
    }

    private void setupDefaultConfig() {
        FileConfiguration cfg = getConfig();
        cfg.addDefault("ayarlar.maksimum-reach", 4.25);
        cfg.addDefault("ayarlar.shard-placeholder", "%player_points%");
        cfg.addDefault("ayarlar.takim-placeholder", "");
        cfg.addDefault("satis-fiyatlari.DIAMOND", 100.0);
        cfg.addDefault("satis-fiyatlari.GOLD_INGOT", 35.0);
        cfg.addDefault("satis-fiyatlari.IRON_INGOT", 15.0);
        cfg.addDefault("satis-fiyatlari.EMERALD", 120.0);
        cfg.addDefault("satis-fiyatlari.COBBLESTONE", 1.0);
        cfg.options().copyDefaults(true);
        saveConfig();
    }

    private void loadConfigData() {
        FileConfiguration cfg = getConfig();
        maxReachMesafe = cfg.getDouble("ayarlar.maksimum-reach", 4.25);
        shardPlaceholder = cfg.getString("ayarlar.shard-placeholder", "%player_points%");
        takimPlaceholder = cfg.getString("ayarlar.takim-placeholder", "");

        fiyatListesi.clear();
        if (cfg.isConfigurationSection("satis-fiyatlari")) {
            for (String key : cfg.getConfigurationSection("satis-fiyatlari").getKeys(false)) {
                Material mat = Material.matchMaterial(key.toUpperCase(Locale.ROOT));
                if (mat != null) {
                    fiyatListesi.put(mat, cfg.getDouble("satis-fiyatlari." + key, 1.0));
                }
            }
        }
    }

    private void hookApis() {
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") != null) {
            RegisteredServiceProvider<LuckPerms> lpProvider = Bukkit.getServicesManager().getRegistration(LuckPerms.class);
            if (lpProvider != null) {
                luckPerms = lpProvider.getProvider();
            }
        }
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            RegisteredServiceProvider<Economy> ecoProvider = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (ecoProvider != null) {
                economy = ecoProvider.getProvider();
            }
        }
        placeholderApiEnabled = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
    }

    private String color(String text) {
        return text == null ? "" : text.replace("&", "§");
    }

    // Gercek RGB renk gecisli "Göktürk" basligi
    private String buildRgbGokturkTitle() {
        String word = "Göktürk";
        int[][] stops = {
                {255, 65, 108},
                {255, 179, 71},
                {67, 233, 123},
                {56, 249, 215},
                {102, 126, 234}
        };
        StringBuilder sb = new StringBuilder();
        int len = word.length();
        for (int i = 0; i < len; i++) {
            float t = (len <= 1) ? 0f : (float) i / (float) (len - 1);
            float scaled = t * (stops.length - 1);
            int idx = Math.min((int) Math.floor(scaled), stops.length - 2);
            float localT = scaled - idx;

            int r = Math.round(stops[idx][0] + (stops[idx + 1][0] - stops[idx][0]) * localT);
            int g = Math.round(stops[idx][1] + (stops[idx + 1][1] - stops[idx][1]) * localT);
            int b = Math.round(stops[idx][2] + (stops[idx + 1][2] - stops[idx][2]) * localT);

            sb.append(String.format("§x§%x§%x§%x§%x§%x§%x§l%c",
                    (r >> 4) & 0xF, r & 0xF,
                    (g >> 4) & 0xF, g & 0xF,
                    (b >> 4) & 0xF, b & 0xF,
                    word.charAt(i)));
        }
        return sb.toString();
    }

    // Ay-yildiz eklemeden saf LuckPerms prefix/suffix tagi
    private String getLpTag(Player player) {
        if (luckPerms != null) {
            User user = luckPerms.getUserManager().getUser(player.getUniqueId());
            if (user != null) {
                CachedMetaData meta = user.getCachedData().getMetaData();
                String prefix = meta.getPrefix();
                String suffix = meta.getSuffix();
                StringBuilder out = new StringBuilder();
                if (prefix != null && !prefix.isEmpty()) {
                    out.append(color(prefix));
                }
                if (suffix != null && !suffix.isEmpty()) {
                    out.append(color(suffix));
                }
                String result = out.toString().trim();
                if (!result.isEmpty()) {
                    return result;
                }
            }
        }
        return "§7Oyuncu";
    }

    private String getMoneyText(Player player) {
        if (economy != null) {
            return MONEY_FORMAT.format(economy.getBalance(player));
        }
        if (placeholderApiEnabled) {
            String parsed = PlaceholderAPI.setPlaceholders(player, "%vault_eco_balance_formatted%");
            if (parsed != null && !parsed.isEmpty() && !parsed.startsWith("%")) {
                return color(parsed);
            }
        }
        return getConfig().getString("oyuncular." + player.getUniqueId() + ".para", "0");
    }

    private void addMoney(Player player, double amount) {
        if (amount <= 0) return;
        if (economy != null) {
            economy.depositPlayer(player, amount);
            return;
        }
        double current = getConfig().getDouble("oyuncular." + player.getUniqueId() + ".para", 0.0);
        getConfig().set("oyuncular." + player.getUniqueId() + ".para", current + amount);
        saveConfig();
    }

    private int getKills(Player player) {
        return player.getStatistic(Statistic.PLAYER_KILLS);
    }

    private int getDeaths(Player player) {
        return player.getStatistic(Statistic.DEATHS);
    }

    private String getPlayTimeText(Player player) {
        int ticks = player.getStatistic(Statistic.PLAY_ONE_MINUTE);
        long totalSeconds = ticks / 20L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        if (hours > 0) {
            return hours + "sa " + minutes + "dk";
        }
        return minutes + "dk";
    }

    private String getShardText(Player player) {
        if (placeholderApiEnabled && shardPlaceholder != null && !shardPlaceholder.isEmpty()) {
            String parsed = PlaceholderAPI.setPlaceholders(player, shardPlaceholder);
            if (parsed != null && !parsed.isEmpty() && !parsed.equals(shardPlaceholder)) {
                return color(parsed);
            }
        }
        return getConfig().getString("oyuncular." + player.getUniqueId() + ".shard", "0");
    }

    private String getTeamText(Player player) {
        if (placeholderApiEnabled && takimPlaceholder != null && !takimPlaceholder.isEmpty()) {
            String parsed = PlaceholderAPI.setPlaceholders(player, takimPlaceholder);
            if (parsed != null && !parsed.isEmpty() && !parsed.equals(takimPlaceholder)) {
                return color(parsed);
            }
        }
        Scoreboard mainBoard = Bukkit.getScoreboardManager() != null
                ? Bukkit.getScoreboardManager().getMainScoreboard()
                : null;
        if (mainBoard != null) {
            Team team = mainBoard.getEntryTeam(player.getName());
            if (team != null) {
                if (!team.getPrefix().isEmpty()) {
                    return color(team.getPrefix().trim());
                }
                return team.getName();
            }
        }
        return getConfig().getString("oyuncular." + player.getUniqueId() + ".takim", "Yok");
    }

    private void updateScoreboardAndTab(Player player) {
        Scoreboard board = player.getScoreboard();
        if (board == null || board == Bukkit.getScoreboardManager().getMainScoreboard()) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
        }

        Objective obj = board.getObjective("gokturksb");
        if (obj == null) {
            obj = board.registerNewObjective("gokturksb", Criteria.DUMMY, buildRgbGokturkTitle());
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        } else {
            obj.setDisplayName(buildRgbGokturkTitle());
        }

        // Sagdaki kirmizi sayilari gizlemek icin benzersiz bos girisler + Team prefix/suffix kullanimi
        List<String> lines = Arrays.asList(
                "§8§m--------------------",
                "§fKill: §c" + getKills(player) + " §8| §fÖlüm: §7" + getDeaths(player),
                "§fOynama: §d" + getPlayTimeText(player),
                "§fPara: §a" + getMoneyText(player),
                "§fShard: §b" + getShardText(player),
                "§fTag: " + getLpTag(player),
                "§fTakım: §e" + getTeamText(player),
                "§7 ",
                "§egokturk.gamesrv.top"
        );

        for (String oldEntry : new HashSet<>(board.getEntries())) {
            board.resetScores(oldEntry);
        }

        int total = lines.size();
        for (int i = 0; i < total; i++) {
            String content = lines.get(i);
            String uniqueInvisibleEntry = "§" + Integer.toHexString(i) + "§r";
            Team lineTeam = board.getTeam("sb_" + i);
            if (lineTeam == null) {
                lineTeam = board.registerNewTeam("sb_" + i);
            }
            if (!lineTeam.hasEntry(uniqueInvisibleEntry)) {
                lineTeam.addEntry(uniqueInvisibleEntry);
            }
            String prefixPart = content.length() > 64 ? content.substring(0, 64) : content;
            String suffixPart = content.length() > 64 ? content.substring(64, Math.min(content.length(), 128)) : "";
            lineTeam.setPrefix(prefixPart);
            lineTeam.setSuffix(suffixPart);
            obj.getScore(uniqueInvisibleEntry).setScore(total - i);
        }

        if (player.getScoreboard() != board) {
            player.setScoreboard(board);
        }

        // TAB listesi: sadece LP tag + oyuncu adi (ay-yildiz yok)
        String lpTag = getLpTag(player);
        String tabName = (lpTag.equals("§7Oyuncu") ? "" : lpTag + " ") + "§f" + player.getName();
        player.setPlayerListName(tabName);
    }

    private void openSellGui(Player player) {
        Inventory inv = Bukkit.createInventory(player, 27, SELL_TITLE);

        ItemStack confirmButton = new ItemStack(Material.EMERALD_BLOCK);
        ItemMeta meta = confirmButton.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§a§lESYALARI SAT VE SIL");
            meta.setLore(Arrays.asList(
                    "§7Sol taraftaki slotlara esya koy.",
                    "§7Tikladiginda esyalar satilir ve §csilinir§7!"
            ));
            confirmButton.setItemMeta(meta);
        }
        inv.setItem(26, confirmButton);

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 1.0f, 1.0f);
    }

    private void processSellAndClear(Player player, Inventory inv, boolean showSummary) {
        double earned = 0.0;
        int soldCount = 0;

        for (int slot = 0; slot < inv.getSize(); slot++) {
            if (slot == 26) continue;
            ItemStack item = inv.getItem(slot);
            if (item == null || item.getType() == Material.AIR) continue;

            Double unitPrice = fiyatListesi.get(item.getType());
            if (unitPrice != null && unitPrice > 0) {
                earned += unitPrice * item.getAmount();
                soldCount += item.getAmount();
            }
            // Istenildigi uzere koyulan esyalari sil
            inv.setItem(slot, null);
        }

        if (earned > 0) {
            addMoney(player, earned);
        }

        if (showSummary) {
            if (earned > 0) {
                player.sendMessage("§a§lSATIS BASARILI! §e" + soldCount + " §aesya satildi, §a+" + MONEY_FORMAT.format(earned) + " §apara eklendi ve esyalar silindi.");
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
            } else {
                player.sendMessage("§eSatilabilir esya bulunamadi, menudeki esyalar silindi.");
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 0.9f);
            }
            updateScoreboardAndTab(player);
        }
    }

    private void startKont(Player staff, Player target, String reason) {
        UUID uuid = target.getUniqueId();
        konttaOlanlar.add(uuid);
        kontSebepleri.put(uuid, reason);
        kontSohbetAcik = true;

        // 15 blok yukari ciksin ve ucabilsin
        Location targetLoc = target.getLocation().clone();
        targetLoc.add(0, 15.0, 0);
        target.teleport(targetLoc);
        target.setAllowFlight(true);
        target.setFlying(true);

        // Kor olsun ve ekraninda "Merhaba hile" yazsin
        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 60 * 5, 1, false, false, false));
        target.sendTitle("§c§lMerhaba hile", "§7Sebep: §e" + reason + " §8| §f/kontsohbet", 10, 80, 15);

        // Envanterin ust yerinde "Kont'a alındın" bilgisi
        target.sendMessage("§8§m----------------------------------------");
        target.sendMessage("§c§l" + KONT_INV_TITLE + " §8» §7Sebep: §e" + reason);
        target.sendMessage("§7Yetkili ile yazismak icin §e/kontsohbet <mesaj> §7kullanabilirsin.");
        target.sendMessage("§8§m----------------------------------------");
        target.playSound(target.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.1f);

        Inventory kontGui = Bukkit.createInventory(target, 9, KONT_INV_TITLE);
        ItemStack infoItem = new ItemStack(Material.BARRIER);
        ItemMeta meta = infoItem.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§c§l" + KONT_INV_TITLE);
            meta.setLore(Arrays.asList("§7Sebep: §e" + reason, "§7Yetkili: §f" + staff.getName()));
            infoItem.setItemMeta(meta);
        }
        kontGui.setItem(4, infoItem);
        target.openInventory(kontGui);

        staff.sendMessage("§a" + target.getName() + " §eadli oyuncu §c" + reason + " §esebebinden konta alindi (15 blok yukari cikarildi).");
    }

    // Hile korumasi: Reach kontrolu + hangi blocktan vurdugunu teyit edip sadece OP'lara duyuru
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onReachCheck(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        Player attacker = (Player) event.getDamager();
        if (attacker.isOp()) return;

        Entity victim = event.getEntity();
        Location eyeLoc = attacker.getEyeLocation();
        Location victimLoc = victim.getLocation().add(0, victim.getHeight() * 0.5, 0);
        double distance = eyeLoc.distance(victimLoc);

        if (distance > maxReachMesafe) {
            long now = System.currentTimeMillis();
            Long lastAlert = reachUyariCooldown.get(attacker.getUniqueId());
            if (lastAlert != null && (now - lastAlert) < 3000L) {
                return;
            }
            reachUyariCooldown.put(attacker.getUniqueId(), now);

            RayTraceResult blockTrace = attacker.getWorld().rayTraceBlocks(
                    eyeLoc,
                    eyeLoc.getDirection(),
                    distance + 1.0
            );
            String hitBlockName = "Hava / Blok Yok";
            if (blockTrace != null && blockTrace.getHitBlock() != null) {
                Block b = blockTrace.getHitBlock();
                hitBlockName = b.getType().name() + " (" + b.getX() + ", " + b.getY() + ", " + b.getZ() + ")";
            } else {
                Block feetBlock = attacker.getLocation().subtract(0, 1, 0).getBlock();
                hitBlockName = feetBlock.getType().name() + " (" + feetBlock.getX() + ", " + feetBlock.getY() + ", " + feetBlock.getZ() + ")";
            }

            String alert = "§4§l[HILE KORUMA] §e" + attacker.getName()
                    + " §c" + String.format(Locale.US, "%.2f", distance) + " §fblok reach ile §e" + victim.getName()
                    + " §fvurdu! §7(Blok: §b" + hitBlockName + "§7)";

            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.isOp()) {
                    online.sendMessage(alert);
                    online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.8f);
                }
            }
            Bukkit.getConsoleSender().sendMessage(alert);
        }
  
