package pic.squad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.resources.Identifier;

import net.fabricmc.api.ModInitializer;

import pic.squad.feature.AutoRefill;
import pic.squad.feature.TeamChest;
import pic.squad.feature.VeinMiner;
import pic.squad.feature.WorldTransfer;

public class SurvivalSquad implements ModInitializer {
	public static final String MOD_ID = "survivalsquad";
	public static final Logger LOGGER = LoggerFactory.getLogger("Survival Squad");

	public static SquadConfig CONFIG = new SquadConfig();

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		CONFIG = SquadConfig.load();

		VeinMiner.register();
		TeamChest.register();
		AutoRefill.register();
		WorldTransfer.register();

		LOGGER.info("Survival Squad ready");
	}
}
