package ru.dtpsaa.sinusac.config;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.dtpsaa.sinusac.SinusAC;

public class Messages {

    private final SinusAC plugin;
    private YamlConfiguration cfg;
    private YamlConfiguration fallback;
    private String locale = "en";

    public Messages(SinusAC plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        if (!new File(this.plugin.getDataFolder(), "locale/en.yml").isFile()) this.plugin.saveResource("locale/en.yml", false);
        if (!new File(this.plugin.getDataFolder(), "locale/ru.yml").isFile()) this.plugin.saveResource("locale/ru.yml", false);
        String requested = this.plugin.getConfig().getString("locale", "en").trim().toLowerCase();
        this.locale = requested.equals("ru") ? "ru" : "en";
        if (!requested.equals("en") && !requested.equals("ru"))
            this.plugin.getLogger().warning("Unsupported locale '" + requested + "', using en.yml.");
        File fallbackFile = new File(this.plugin.getDataFolder(), "locale/en.yml");
        File file = new File(this.plugin.getDataFolder(), "locale/" + this.locale + ".yml");
        this.fallback = YamlConfiguration.loadConfiguration(fallbackFile);
        this.cfg = YamlConfiguration.loadConfiguration(file);
        try (var reader = new java.io.InputStreamReader(
                java.util.Objects.requireNonNull(plugin.getResource("locale/" + this.locale + ".yml")),
                java.nio.charset.StandardCharsets.UTF_8)) {
            this.cfg.setDefaults(YamlConfiguration.loadConfiguration(reader));
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("Failed to load bundled messages: " + e.getMessage());
        }
    }

    public String get(String path) {
        String msg = this.cfg.getString(path);
        if (msg == null)
            msg = this.fallback.getString(path, "&cMissing path: " + path);
        return ChatColor.translateAlternateColorCodes('&',
                msg.replace("{prefix}", prefix()));
    }

    public List<String> getList(String path) {
        List<String> rawList = this.cfg.getStringList(path);
        if (rawList.isEmpty())
            rawList = this.fallback.getStringList(path);
        String prefix = prefix();
        List<String> coloredList = new ArrayList<>();
        for (String line : rawList)
            coloredList.add(ChatColor.translateAlternateColorCodes('&', line.replace("{prefix}", prefix)));
        return coloredList;
    }

    public String getLocale() {
        return this.locale;
    }

    private String prefix() {
        String value = this.cfg.getString("prefix");
        return value != null ? value : this.fallback.getString("prefix", "");
    }
}
