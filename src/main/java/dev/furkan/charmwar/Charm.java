package dev.furkan.charmwar;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.List;

public enum Charm {
    FLIGHT(
            "flight", "Uçuş", Material.FEATHER, 10,
            "&7Sağ tıkla kendini yaklaşık &b10 blok&7 yukarı fırlat.",
            "&7Toplam &e3 kullanım&7 hakkı vardır.",
            "&8Peş peşe kullanılabilir."
    ),
    RABBIT(
            "rabbit", "Tavşan Çarmı", Material.RABBIT_FOOT, 11,
            "&7Sana &b20 saniye&7 boyunca", "&bZıplama Desteği II&7 verir.",
            "&7Bekleme süresi: &e3 dakika"
    ),
    FIRE_SHIELD(
            "fire_shield", "Ateş Kalkanı Çarmı", Material.BLAZE_POWDER, 12,
            "&7Etrafında genişleyen ateş halkası oluşturur.",
            "&c5x5 alan&7 içindeki düşmanlara &c5 kalp&7 hasar,",
            "&cyanma&7 ve yaklaşık &e10 blok&7 geri savurma uygular.",
            "&7Bekleme süresi: &e5 dakika"
    ),
    SLAM(
            "slam", "Zıplatma", Material.SLIME_BALL, 14,
            "&7Yeşil slime parçacıklarıyla bir alan oluşturur.",
            "&c5x5 alan&7 içindeki düşmanları yaklaşık", "&c50 blok&7 yukarı fırlatır.",
            "&7Bekleme süresi: &e3 dakika"
    ),
    ICE_SEAL(
            "ice_seal", "Buz Mührü", Material.SNOWBALL, 15,
            "&7Bir oyuncuya sağ tıklayarak onu dondur.",
            "&75 saniye boyunca hareket ve bakış yönü kilitlenir.",
            "&7Bekleme süresi: &e3 dakika"
    ),
    TELEPORT(
            "teleport", "Işınlanma Çarmı", Material.PHANTOM_MEMBRANE, 16,
            "&7İlk sağ tıkta bulunduğun konumu işaretler.",
            "&730 saniye içinde tekrar sağ tıklarsan", "&7ilk konumuna geri dönersin."
    );

    private final String id;
    private final String displayName;
    private final Material material;
    private final int menuSlot;
    private final List<String> description;

    Charm(String id, String displayName, Material material, int menuSlot, String... description) {
        this.id = id;
        this.displayName = displayName;
        this.material = material;
        this.menuSlot = menuSlot;
        this.description = Arrays.asList(description);
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public Material material() {
        return material;
    }

    public int menuSlot() {
        return menuSlot;
    }

    public List<String> description() {
        return description;
    }

    public static Charm byId(String id) {
        if (id == null) return null;
        for (Charm charm : values()) {
            if (charm.id.equalsIgnoreCase(id)) return charm;
        }
        return null;
    }

    public static Charm byMenuSlot(int slot) {
        for (Charm charm : values()) {
            if (charm.menuSlot == slot) return charm;
        }
        return null;
    }
}
