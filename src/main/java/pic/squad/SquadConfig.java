package pic.squad;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

/** config/survivalsquad.json — every feature can be turned off. */
public class SquadConfig {
	public boolean veinMiner = true;
	public int veinMinerMaxBlocks = 64;
	public boolean teamChest = true;
	public boolean autoRefill = true;
	public boolean creeperSafeBuilds = true;
	public boolean noFarmlandTrample = true;
	public boolean worldTransfer = true;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static SquadConfig load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("survivalsquad.json");
		SquadConfig config = new SquadConfig();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file)) {
				SquadConfig read = GSON.fromJson(reader, SquadConfig.class);
				if (read != null) {
					config = read;
				}
			} catch (Exception e) {
				SurvivalSquad.LOGGER.error("Could not read {}, using defaults", file, e);
			}
		}
		config.veinMinerMaxBlocks = Math.max(1, Math.min(256, config.veinMinerMaxBlocks));
		try (Writer writer = Files.newBufferedWriter(file)) {
			GSON.toJson(config, writer);
		} catch (IOException e) {
			SurvivalSquad.LOGGER.error("Could not write {}", file, e);
		}
		return config;
	}
}
