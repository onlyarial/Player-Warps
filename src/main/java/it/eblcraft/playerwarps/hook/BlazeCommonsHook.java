package it.eblcraft.playerwarps.hook;

import it.eblcraft.playerwarps.PlayerWarps;
import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Reflection-based soft-dependency hook for {@code BlazeCommons3} (BlazeCoins billing API).
 * Keeps the repository buildable without private Maven credentials while invoking the exact
 * runtime {@code EblCraftProvider} / {@code VendorRegistry} / {@code Vendor} contracts.
 *
 * <p><strong>Note:</strong> {@link #debit(UUID, int, String)} and {@link #credit(UUID, int, String)}
 * write to MongoDB and publish PubSub updates inside BlazeCommons3, so they must always be called
 * from an asynchronous scheduler task.</p>
 */
public final class BlazeCommonsHook {
    public record TxResult(boolean success, String errorCode) {
        public static TxResult ok() {
            return new TxResult(true, null);
        }

        public static TxResult fail(String errorCode) {
            return new TxResult(false, errorCode == null ? "UNKNOWN" : errorCode);
        }
    }

    private final PlayerWarps plugin;
    private Object eblCraft;
    private Object vendor;
    private Method getBlazePlayerMethod;
    private Method getCoinsMethod;
    private Method executeTxMethod;
    private Method txSuccessfulMethod;
    private Method txErrorMethod;
    private Class<?> txTypeClass;

    public BlazeCommonsHook(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        reset();
        if (!Bukkit.getPluginManager().isPluginEnabled("BlazeCommons3")) return;
        try {
            Class<?> providerClass = Class.forName("it.eblcraft.network.EblCraftProvider");
            Object instance = providerClass.getMethod("get").invoke(null);
            if (instance == null) {
                plugin.getLogger().warning("BlazeCommons3 rilevato ma EblCraftProvider.get() è null.");
                return;
            }

            Object vendorRegistry = instance.getClass().getMethod("getVendorRegistry").invoke(instance);
            if (vendorRegistry == null) {
                plugin.getLogger().warning("BlazeCommons3 rilevato ma VendorRegistry non è disponibile.");
                return;
            }

            String vendorId = plugin.getConfig().getString("sponsored.vendor-id", "playerwarps_sponsor");
            String vendorName = plugin.getConfig().getString("sponsored.vendor-name", "PlayerWarps Sponsor");
            String vendorDesc = plugin.getConfig().getString("sponsored.vendor-description", "Sponsorizzazione slot PlayerWarps");

            Method registerMethod = vendorRegistry.getClass().getMethod(
                    "getOrRegisterVendor", String.class, String.class, String.class
            );
            Object registeredVendor = registerMethod.invoke(vendorRegistry, vendorId, vendorName, vendorDesc);
            if (registeredVendor == null) {
                plugin.getLogger().warning("Impossibile registrare il vendor BlazeCommons3 '" + vendorId + "'.");
                return;
            }

            Class<?> txType = Class.forName("it.eblcraft.billing.transaction.TransactionType");
            Class<?> blazePlayerClass = Class.forName("it.eblcraft.blazeplayer.BlazePlayer");
            Class<?> executionAttemptClass = Class.forName("it.eblcraft.billing.transaction.ExecutionAttempt");

            this.eblCraft = instance;
            this.vendor = registeredVendor;
            this.txTypeClass = txType;
            this.getBlazePlayerMethod = instance.getClass().getMethod("getBlazePlayer", UUID.class);
            this.getCoinsMethod = blazePlayerClass.getMethod("getCoins");
            this.executeTxMethod = registeredVendor.getClass().getMethod(
                    "executeTransaction", UUID.class, txType, int.class, String.class
            );
            this.txSuccessfulMethod = executionAttemptClass.getMethod("isSuccessful");
            this.txErrorMethod = executionAttemptClass.getMethod("getError");
        } catch (Throwable ex) {
            reset();
            plugin.getLogger().warning("Impossibile inizializzare l'hook BlazeCommons3: " + ex.getMessage());
        }
    }

    private void reset() {
        this.eblCraft = null;
        this.vendor = null;
        this.getBlazePlayerMethod = null;
        this.getCoinsMethod = null;
        this.executeTxMethod = null;
        this.txSuccessfulMethod = null;
        this.txErrorMethod = null;
        this.txTypeClass = null;
    }

    public boolean isAvailable() {
        return eblCraft != null && vendor != null;
    }

    public OptionalInt getBalance(UUID playerUuid) {
        if (!isAvailable() || playerUuid == null) return OptionalInt.empty();
        try {
            Object maybePlayer = getBlazePlayerMethod.invoke(eblCraft, playerUuid);
            if (!(maybePlayer instanceof Optional<?> optional) || optional.isEmpty()) {
                return OptionalInt.empty();
            }
            Object coins = getCoinsMethod.invoke(optional.get());
            if (coins instanceof Number number) {
                return OptionalInt.of(number.intValue());
            }
            return OptionalInt.empty();
        } catch (Throwable ex) {
            plugin.getLogger().warning("Errore lettura saldo BlazeCoins per " + playerUuid + ": " + ex.getMessage());
            return OptionalInt.empty();
        }
    }

    public TxResult debit(UUID playerUuid, int amount, String description) {
        return executeTransaction(playerUuid, "DEBIT", amount, description);
    }

    public TxResult credit(UUID playerUuid, int amount, String description) {
        return executeTransaction(playerUuid, "CREDIT", amount, description);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private TxResult executeTransaction(UUID playerUuid, String typeName, int amount, String description) {
        if (!isAvailable() || playerUuid == null || amount <= 0) {
            return TxResult.fail("UNAVAILABLE");
        }
        try {
            Object txType = Enum.valueOf((Class<Enum>) txTypeClass, typeName);
            Object attempt = executeTxMethod.invoke(vendor, playerUuid, txType, amount, description);
            if (attempt == null) {
                return TxResult.fail("UNKNOWN");
            }
            boolean success = Boolean.TRUE.equals(txSuccessfulMethod.invoke(attempt));
            if (success) {
                return TxResult.ok();
            }
            Object error = txErrorMethod.invoke(attempt);
            String code = error instanceof Enum<?> e ? e.name() : (error == null ? "UNKNOWN" : String.valueOf(error));
            return TxResult.fail(code);
        } catch (Throwable ex) {
            plugin.getLogger().warning("Errore transazione BlazeCoins (" + typeName + " " + amount + " per " + playerUuid + "): " + ex.getMessage());
            return TxResult.fail("UNKNOWN");
        }
    }
}
