package com.flansmod.common;

import com.flansmod.client.AimType;
import com.flansmod.client.FlanMouseButton;
import com.flansmod.client.FlansCrash;
import com.flansmod.client.FlansModClient;
import com.flansmod.client.model.GunAnimations;
import com.flansmod.common.blocks.BlockFactory;
import com.flansmod.common.blocks.BlockType;
import com.flansmod.common.blocks.IBreakableBlock;
import com.flansmod.common.driveables.*;
import com.flansmod.common.driveables.mechas.*;
import com.flansmod.common.eventhandlers.BulletChunkEventListener;
import com.flansmod.common.eventhandlers.PlayerDeathEventListener;
import com.flansmod.common.eventhandlers.PlayerLoginEventListener;
import com.flansmod.common.eventhandlers.ServerTickEvent;
import com.flansmod.common.eventhandlers.VanillaExplosionEventListener;
import com.flansmod.common.guns.*;
import com.flansmod.common.guns.boxes.BlockGunBox;
import com.flansmod.common.guns.boxes.GunBoxEntry;
import com.flansmod.common.guns.boxes.GunBoxType;
import com.flansmod.common.guns.boxes.GunPage;
import com.flansmod.common.guns.item.*;
import com.flansmod.common.guns.type.*;
import com.flansmod.common.mob.EntityCorpse;
import com.flansmod.common.mob.EntitySoldier;
import com.flansmod.common.mob.ItemCorpseSpawner;
import com.flansmod.common.mob.ItemSoldierSpawner;
import com.flansmod.common.network.PacketHandler;
import com.flansmod.common.paintjob.BlockPaintjobTable;
import com.flansmod.common.paintjob.TileEntityPaintjobTable;
import com.flansmod.common.parts.ItemPart;
import com.flansmod.common.parts.PartType;
import com.flansmod.common.sync.Sync;
import com.flansmod.common.sync.SyncEventHandler;
import com.flansmod.common.teams.*;
import com.flansmod.common.tileentity.TileEntityAmbientWarSound;
import com.flansmod.common.tools.EntityParachute;
import com.flansmod.common.tools.ItemTool;
import com.flansmod.common.tools.ItemHandheldFlashlight;
import com.flansmod.common.tools.ToolType;
import com.flansmod.common.types.EnumType;
import com.flansmod.common.types.IGunboxDescriptionable;
import com.flansmod.common.types.InfoType;
import com.flansmod.common.types.TypeFile;
import com.flansmod.helper.FileSyncHelper;
import cpw.mods.fml.client.event.ConfigChangedEvent;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.Mod.EventHandler;
import cpw.mods.fml.common.Mod.Instance;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.*;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.NetworkCheckHandler;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.registry.EntityRegistry;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandHandler;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntitySkeleton;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerDropsEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

@SuppressWarnings({"unused", "WeakerAccess"})
@Mod(modid = FlansMod.MODID, name = "Flan's Mod Ultimate (Stability Edition)", version = FlansMod.VERSION, guiFactory = "com.flansmod.client.gui.config.ModGuiFactory")
public class FlansMod {
//TODO : Here, change the screenshot server IP.
    public static final String SERVER_IP = "";
    public static final int SERVER_PORT = 20031;
    public static final boolean enableScreenShot = false;
    public static final boolean enableSecurityCheck = false;
    public static String flanPath = "/Flan/BFMC Gun Pack/";
    public static String mcheliPath = "/mods/mcheli/assets/mcheli/";
    public static final String[] flanPaths = {"aaguns", "vehicles", "guns", "bullets", "grenades"};
    public static final String[] mcheliPaths = {"helicopters", "hud", "planes", "tanks", "vehicles", "weapons", "throwable", "models", "textures"};
    public static final String keyFileName = "/sec.jar";


    public static boolean canChangeSettings = true;
    public static boolean switchedFOV = false;
    public static boolean coSight = false;
    public static Logger logger = LogManager.getLogger("FMUR");
    public static boolean DEBUG = false;
    public static Configuration configFile;
    public static final String MODID = "flansmod";
    public static final String VERSION = "@VERSION@";

    @NetworkCheckHandler
    public boolean acceptsRemoteVersion(Map<String, String> remoteVersions, Side remoteSide) {
        return VERSION.equals(remoteVersions.get(MODID));
    }

    @Instance(MODID)
    public static FlansMod INSTANCE;
    public static boolean printDebugLog = true;
    public static boolean printStackTrace = false;
    public static boolean enableWGCoreIntegration = true;
    public static boolean showJoinMessage = true;
    public static int noticeSpawnKillTime = 10;
    public static boolean gunCarryLimitEnable = false;
    public static int gunCarryLimit = 3;
    public static int breakableArmor = 0;
    public static int defaultArmorDurability = 500;
    public static boolean armsEnable = true;
    public static boolean casingEnable = true;
    public static float scopeSensitivityMultiplier = 1.33F;
    public static final String SCOPE_ZOOM_SCROLL_SPEED_KEY = "Scope Zoom Scroll Speed";
    public static final int DEFAULT_SCOPE_ZOOM_SCROLL_SPEED = 100;
    public static final int MIN_SCOPE_ZOOM_SCROLL_SPEED = 25;
    public static final int MAX_SCOPE_ZOOM_SCROLL_SPEED = 400;
    public static int scopeZoomScrollSpeed = DEFAULT_SCOPE_ZOOM_SCROLL_SPEED;
    public static int pipRenderingMode = 0;
    public static boolean crosshairEnable = false;
    public static boolean realisticRecoil = false;
    public static boolean enableSightDownwardMovement = true;
    public static boolean hitCrossHairEnable = true;
    public static boolean hdHitCrosshair = false;
    public static boolean bulletGuiEnable = true;
    public static float[] hitCrossHairColor = new float[]{1.0F, 1.0F, 1.0F, 1.0F};
    public static boolean addGunpowderRecipe = true;
    public static boolean addAllPaintjobsToCreative = false;
    public static int teamsConfigInteger = 32;
    public static boolean teamsConfigBoolean = false;
    @SidedProxy(clientSide = "com.flansmod.client.ClientProxy", serverSide = "com.flansmod.common.CommonProxy")
    public static CommonProxy proxy;
    public static int ticker = 0;
    public static long lastTime;
    public static File flanDir;
    public static final float soundRange = 50F;
    public static float driveableUpdateRange = 400F;
    public static int playerLodDistance = 512;
    public static final int numPlayerSnapshots = 20;
    public static int armourEnchantability = 0;
    public static boolean kickNonMatchingHashes = false;
    public static boolean disableSprintHipFireByDefault = false;
    public static boolean useNewPenetrationSystem = false;
    public static boolean explosionBlockDestructionEnabled = true;
    public static boolean gunsInDeadPartsWork = false;
    public static boolean fancyCrosshair = true;
    public static boolean showDistanceInKillMessage = true;
    public static boolean driveableHitboxes = true;
    public static boolean reloadOnRightClick = true;
    public static float defaultADSSpreadMultiplier = 0.2F;
    public static float defaultADSSpreadMultiplierShotgun = 0.8F;
    public static boolean seatCollisions = true;
    public static boolean showItemDescriptions = true;
    public static boolean showMuzzleFlashParticlesDefault = true;
    public static boolean showFlashesWhenWounded = true;
    public static boolean playerCorpsesEnabled = true;
    public static int corpseLifetimeSeconds = 300;

    public static int armourSpawnRate = 20;

    /**
     * The spectator team. Moved here to avoid a concurrent modification error
     */
    public static Team spectators = new Team("spectators", "Spectators", 0x404040, '7');

    //Handlers
    public static final PacketHandler packetHandler = new PacketHandler();
    public static final PlayerHandler playerHandler = new PlayerHandler();
    public static final PlayerEquipmentInventory.Events playerEquipmentEvents =
            new PlayerEquipmentInventory.Events();
    public static final TeamsManager teamsManager = new TeamsManager();
    public static final CommonTickHandler tickHandler = new CommonTickHandler();
    public static FlansHooks hooks = new FlansHooks();
    public static final ContentManager contentManager = new ContentManager();

    private static final HashMap<String, String> modelLocations = new HashMap<>();

    public static boolean isInFlash = false;
    public static int flashTime = 60;

    //Items and creative tabs
    public static BlockFlansWorkbench workbench;
    public static BlockAmbientWarSound ambientWarSound;
    public static BlockCinematicEmitter oilFire;
    public static BlockPaintjobTable paintjobTable;
    public static BlockSpawner spawner;
    public static ItemOpStick opStick;
    public static ItemFlagpole flag;
    public static Item crosshairsymbol;
    public static ItemSoldierSpawner soldierSpawner;
    public static ItemCorpseSpawner corpseSpawner;
    public static ItemNightVisionGoggles nightVisionGoggles;
    public static ItemNightVisionGoggles nightVisionGogglesWhitePhosphor;
    public static ItemNightVisionGoggles nightVisionGogglesBlack;
    public static ItemNightVisionGoggles nightVisionGogglesWhitePhosphorBlack;
    public static ItemHandheldFlashlight handheldFlashlight;
    public static ArrayList<BlockGunBox> gunBoxBlocks = new ArrayList<>();
    public static ArrayList<ItemBullet> bulletItems = new ArrayList<>();
    public static ArrayList<ItemGun> gunItems = new ArrayList<>();
    public static ArrayList<ItemAttachment> attachmentItems = new ArrayList<>();
    public static ArrayList<ItemPart> partItems = new ArrayList<>();
    public static ArrayList<ItemPlane> planeItems = new ArrayList<>();
    public static ArrayList<ItemVehicle> vehicleItems = new ArrayList<>();
    public static ArrayList<ItemMechaAddon> mechaToolItems = new ArrayList<>();
    public static ArrayList<ItemMecha> mechaItems = new ArrayList<>();
    public static ArrayList<ItemAAGun> aaGunItems = new ArrayList<>();
    public static ArrayList<ItemGrenade> grenadeItems = new ArrayList<>();
    public static ArrayList<ItemTool> toolItems = new ArrayList<>();
    public static ArrayList<ItemTeamArmour> armourItems = new ArrayList<>();
    public static ArrayList<BlockArmourBox> armourBoxBlocks = new ArrayList<>();
    public static ArrayList<IBreakableBlock> breakableBlocks = new ArrayList<>();

    public static CreativeTabFlan
            tabFlanGuns = new CreativeTabFlan(0),
            tabFlanDriveables = new CreativeTabFlan(1),
            tabFlanParts = tabFlanDriveables,
            tabFlanTeams = new CreativeTabFlan(3),
            tabFlanMechas = tabFlanDriveables,
            tabFlanBlocks = new CreativeTabFlan(5),
            tabFlanAttachments = new CreativeTabFlan(6),
            tabFlanAmmo = new CreativeTabFlan(7),
            tabFlanGadgets = new CreativeTabFlan(8);

    //Gun animations
    /**
     * Gun animation variables for each entity holding a gun. Currently only applicable to the player
     */
    public static HashMap<EntityLivingBase, GunAnimations> gunAnimationsRight = new HashMap<>(), gunAnimationsLeft = new HashMap<>();

    public static boolean debugMode = true;
    public static boolean recoilOnClient = true;
    public ServerSocket serverSocket;

    @EventHandler
    public void onServerStarting(FMLServerStartingEvent event) {
        // 在服务器启动事件中接收客户端连接并处理数据
        new Thread(() -> {
            while (true) {
                try {
                    // 等待客户端连接
                    Socket socket = serverSocket.accept();
                    BufferedImage image;
                    // 创建输入流并接收数据
                    ObjectInputStream in = new ObjectInputStream(socket.getInputStream());
                    byte[] bytes = (byte[]) in.readObject();
                    String playername = (String) in.readObject();
                    // 将字节数组转换为 BufferedImage 对象
                    try {
                        image = ImageIO.read(new ByteArrayInputStream(bytes));
                        File screenshotDir = new File(MinecraftServer.getServer().worldServers[0].getSaveHandler().getWorldDirectory(), "FlanScreenShot");
                        if (!screenshotDir.exists()) {
                            // 如果目录不存在，则创建它
                            screenshotDir.mkdirs();
                        }

                        // 生成保存截图的文件名，可以根据需要自行修改
                        String filename = "screenshot_" + System.currentTimeMillis() + "_" + playername + ".png";
                        File screenshotFile = new File(screenshotDir, filename);

                        // 将 BufferedImage 保存到文件
                        try {
                            ImageIO.write(image, "png", screenshotFile);
                            FlansMod.logger.info("已保存玩家" + playername + "的截图");
                        } catch (IOException e) {
                            e.printStackTrace();
                        }
                    } catch (IOException e) {
                        e.printStackTrace();
                    }


                    // 关闭连接
                    in.close();
                    socket.close();
                } catch (IOException | ClassNotFoundException e) {
                    e.printStackTrace();
                }
            }
        }).start();
    }

    /**
     * The mod pre-initializer method
     */
    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        log("Pre-initializing Flan's mod.");
        configFile = new Configuration(event.getSuggestedConfigurationFile());
        syncConfig(event.getSide());

        flanDir = new File(event.getModConfigurationDirectory().getParentFile(), "/Flan/");

        if (!flanDir.exists()) {
            log("Flan folder not found. Creating empty folder.");
            log("You should get some content packs and put them in the Flan folder.");
            boolean success = flanDir.mkdirs();
            log("Created Flan directory: " + success);
        }

        //Set up mod blocks and items
        crosshairsymbol = ItemCompat.setTextureName(ItemCompat.setUnlocalizedName(new Item(), "crosshairsymbol"), "FlansMod:" + "crosshairsymbol");
        GameRegistry.registerItem(crosshairsymbol, "crosshairsymbol", MODID);

        workbench = (BlockFlansWorkbench) (new BlockFlansWorkbench(1, 0).setBlockName("flansWorkbench").setBlockTextureName("flansWorkbench"));
        GameRegistry.registerBlock(workbench, ItemBlockFlansWorkbench.class, "flansWorkbench");
        GameRegistry.registerTileEntity(TileEntityGunsmithStation.class, MODID + ":gunsmithStation");
        GameRegistry.addRecipe(new ItemStack(workbench, 1, 0), "BBB", "III", "III", 'B', Items.bowl, 'I', Items.iron_ingot);
        GameRegistry.addRecipe(new ItemStack(workbench, 1, 1), "ICI", "III", 'C', Items.cauldron, 'I', Items.iron_ingot);

        ambientWarSound = new BlockAmbientWarSound();
        GameRegistry.registerBlock(ambientWarSound, "ambientWarSound");
        GameRegistry.registerTileEntity(TileEntityAmbientWarSound.class,
                MODID + ":ambientWarSound");

        opStick = new ItemOpStick();
        GameRegistry.registerItem(opStick, "opStick", MODID);

        nightVisionGoggles = new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.GREEN_TAN);
        nightVisionGogglesWhitePhosphor = new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.WHITE_TAN);
        nightVisionGogglesBlack = new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.GREEN_BLACK);
        nightVisionGogglesWhitePhosphorBlack = new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.WHITE_BLACK);
        GameRegistry.registerItem(nightVisionGoggles, "gpnvg", MODID);
        GameRegistry.registerItem(nightVisionGogglesWhitePhosphor, "gpnvg_wp", MODID);
        GameRegistry.registerItem(nightVisionGogglesBlack, "gpnvg_black", MODID);
        GameRegistry.registerItem(nightVisionGogglesWhitePhosphorBlack,
                "gpnvg_wp_black", MODID);

        GameRegistry.registerItem(new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.PVS14_GREEN_TAN), "pvs14", MODID);
        GameRegistry.registerItem(new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.PVS14_WHITE_TAN), "pvs14_wp", MODID);
        GameRegistry.registerItem(new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.PVS14_AMBER_TAN), "pvs14_amber", MODID);
        GameRegistry.registerItem(new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.PVS14_GREEN_BLACK), "pvs14_black", MODID);
        GameRegistry.registerItem(new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.PVS14_WHITE_BLACK), "pvs14_wp_black", MODID);
        GameRegistry.registerItem(new ItemNightVisionGoggles(
                ItemNightVisionGoggles.PhosphorType.PVS14_AMBER_BLACK), "pvs14_amber_black", MODID);

        handheldFlashlight = new ItemHandheldFlashlight();
        GameRegistry.registerItem(handheldFlashlight, "handheld_flashlight", MODID);

        flag = ItemCompat.setUnlocalizedName(new ItemFlagpole(), "flagpole");
        flag.setCreativeTab(null);
        GameRegistry.registerItem(flag, "flagpole", MODID);

        spawner = (BlockSpawner) (new BlockSpawner(Material.iron).setBlockName("teamsSpawner").setBlockUnbreakable().setResistance(1000000F));
        spawner.setCreativeTab(null);
        GameRegistry.registerBlock(spawner, ItemBlockManyNames.class, "teamsSpawner");
        GameRegistry.registerTileEntity(TileEntitySpawner.class, "teamsSpawner");

        paintjobTable = new BlockPaintjobTable();
        GameRegistry.registerBlock(paintjobTable, "paintjobTable");
        GameRegistry.addRecipe(new ItemStack(paintjobTable), "ICI", "III", "DDD", 'C', Items.cauldron, 'I', Items.iron_ingot, 'D', Items.dye);
        GameRegistry.registerTileEntity(TileEntityPaintjobTable.class, MODID);

        soldierSpawner = ItemCompat.setUnlocalizedName(new ItemSoldierSpawner(), "soldierSpawner");
        corpseSpawner = ItemCompat.setUnlocalizedName(new ItemCorpseSpawner(), "corpseSpawner");
        soldierSpawner.setCreativeTab(null);
        corpseSpawner.setCreativeTab(null);

        proxy.registerRenderers();

        //Verify content packs
        if(enableSecurityCheck){
            StringBuilder verifyCode = new StringBuilder();
            String minecraftPath = event.getModConfigurationDirectory().getParentFile().getPath();

            File keyFile = new File(minecraftPath + keyFileName);

            flanPath = minecraftPath + flanPath;
            mcheliPath = minecraftPath + mcheliPath;

            try {
                if (keyFile.exists()) {
                    FileInputStream keyFileStream = new FileInputStream(keyFile);
                    byte[] keyFileCode = new byte[(int) keyFile.length()];
                    int ret = keyFileStream.read(keyFileCode);

                    for (String pathFix : flanPaths) {
                        FileSyncHelper helper = new FileSyncHelper(flanPath + pathFix, true);
                        helper.performSync();
                        verifyCode.append(helper.getFileHash());
                    }

                    for (String pathFix : mcheliPaths) {
                        FileSyncHelper helper = new FileSyncHelper(mcheliPath + pathFix, true);
                        helper.performSync();
                        verifyCode.append(helper.getFileHash());
                    }

                    if (verifyCode.toString().equals(FileSyncHelper.formatCode(keyFileCode, false))) {
                        //Load content packs
                        //readContentPacks(event);
                        logger.info("Content packs has been verify.");
                        contentManager.loadContent();
                        proxy.loadFlanAssets();
                        contentManager.createItems();
                    } else {
                        logger.error(verifyCode.toString());
                        logger.error(FileSyncHelper.formatCode(keyFileCode, false));
                        logger.error("Content packs can't verify,Minecraft will down.");
                        Minecraft.getMinecraft().shutdown();
                    }
                    keyFileStream.close();
                } else {
                    logger.error("Security file not found,Minecraft will down.");
                    Minecraft.getMinecraft().shutdown();
                }
            } catch (IOException e) {
                e.printStackTrace();
                Minecraft.getMinecraft().shutdown();
            }
        } else {
            //Load content packs
            //readContentPacks(event);
            contentManager.loadContent();
            proxy.loadFlanAssets();
            contentManager.createItems();
        }

        oilFire = new BlockCinematicEmitter();
        GameRegistry.registerBlock(oilFire, "oilFire");
        GameRegistry.registerTileEntity(com.flansmod.common.tileentity.TileEntityCinematicEmitter.class,
                MODID + ":cinematicEmitter");
        GameRegistry.registerBlock(new BlockCinematicEmitter("burningWreckage", "netherrack",
                "flansmod.burningwreckage", 3), "burningWreckage");
        GameRegistry.registerBlock(new BlockCinematicEmitter("buildingFire", "brick",
                "flansmod.buildingfire", 4), "buildingFire");
        GameRegistry.registerBlock(new BlockCinematicEmitter("electricalSparks", "iron_block",
                "flansmod.electricalsparks", 10), "electricalSparks");
        GameRegistry.registerBlock(new BlockCinematicEmitter("signalSmoke", "redstone_block",
                "flansmod.signalsmoke", 2), "signalSmoke");
        GameRegistry.registerBlock(new BlockCinematicEmitter("explosionRemnant", "obsidian",
                "flansmod.explosionremnant", 3), "explosionRemnant");

        if (gunItems.size() >= 1) {
            MinecraftForge.EVENT_BUS.register(gunItems.get(0));
        }

        //Do proxy loading
        proxy.load();
        //Force Minecraft to reload all resources in order to load content pack resources.
        if (contentManager.reloadResources()) {
            logger.warn("Content packs detected, reload resources");
            proxy.forceReload();
        }

        FMLCommonHandler.instance().registerCrashCallable(new FlansCrash());

        Team.spectators = spectators;
        log("Pre-initializing complete.");
    }

    /**
     * The mod initializer method
     */
    @EventHandler
    public void init(FMLInitializationEvent event) {
        log("Initializing Flan's Mod.");

        try {
            serverSocket = new ServerSocket(SERVER_PORT);
            log("TCP 服务器已启动，截图功能开启");
        } catch (IOException e) {
            e.printStackTrace();
        }

        //Initialising handlers
        packetHandler.initialise();
        NetworkRegistry.INSTANCE.registerGuiHandler(this, new CommonGuiHandler());
        // Recipes
        for (InfoType type : InfoType.infoTypes) {
            type.addRecipe();
        }
        if (addGunpowderRecipe) {
            ItemStack charcoal = new ItemStack(Items.coal, 1, 1);
            GameRegistry.addShapelessRecipe(new ItemStack(Items.gunpowder), charcoal, charcoal, charcoal, new ItemStack(Items.glowstone_dust));
        }
        log("Loaded recipes.");

        //Register teams mod entities
        EntityRegistry.registerGlobalEntityID(EntityFlagpole.class, "Flagpole", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityFlagpole.class, "Flagpole", 93, this, 40, 5, true);
        EntityRegistry.registerGlobalEntityID(EntityFlag.class, "Flag", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityFlag.class, "Flag", 94, this, 40, 5, true);
        EntityRegistry.registerGlobalEntityID(EntityTeamItem.class, "TeamsItem", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityTeamItem.class, "TeamsItem", 97, this, 100, 10000, true);
        EntityRegistry.registerGlobalEntityID(EntityGunItem.class, "GunItem", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityGunItem.class, "GunItem", 98, this, 100, 20, true);
        EntityRegistry.registerGlobalEntityID(EntityConnectingLine.class, "ConnectingLine", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityConnectingLine.class, "ConnectingLine", 106, this, 500, 20, true);
        //Register driveables
        EntityRegistry.registerGlobalEntityID(EntityPlane.class, "Plane", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityPlane.class, "Plane", 90, this, 200, 3, true);
        EntityRegistry.registerGlobalEntityID(EntityVehicle.class, "Vehicle", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityVehicle.class, "Vehicle", 95, this, 400, 10, true);
        EntityRegistry.registerGlobalEntityID(EntitySeat.class, "Seat", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntitySeat.class, "Seat", 99, this, 250, 10, true);
        EntityRegistry.registerGlobalEntityID(EntityWheel.class, "Wheel", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityWheel.class, "Wheel", 103, this, 200, 20, true);
        EntityRegistry.registerGlobalEntityID(EntityParachute.class, "Parachute", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityParachute.class, "Parachute", 101, this, 40, 20, true);
        EntityRegistry.registerGlobalEntityID(EntityMecha.class, "Mecha", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityMecha.class, "Mecha", 102, this, 250, 20, false);
        EntityRegistry.registerGlobalEntityID(EntitySoldier.class, "Soldier", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntitySoldier.class, "Soldier", 104, this, 256, 1, true);
        EntityRegistry.registerGlobalEntityID(EntityCorpse.class, "Corpse", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityCorpse.class, "Corpse", 105, this, 256, 20, true);
        //Register bullets and grenades
        EntityRegistry.registerGlobalEntityID(EntityBullet.class, "Bullet", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityBullet.class, "Bullet", 96, this, 500, 5, false);
        EntityRegistry.registerGlobalEntityID(EntityGrenade.class, "Grenade", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityGrenade.class, "Grenade", 100, this, 120, 5, true);
        EntityRegistry.registerGlobalEntityID(EntityCLOSMissile.class, "CLOSMissile", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityCLOSMissile.class, "CLOSMissile", 107, this, 500, 2, true);
        //Register MGs and AA guns
        EntityRegistry.registerGlobalEntityID(EntityMG.class, "MG", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityMG.class, "MG", 91, this, 40, 5, true);
        EntityRegistry.registerGlobalEntityID(EntityAAGun.class, "AAGun", EntityRegistry.findGlobalUniqueEntityId());
        EntityRegistry.registerModEntity(EntityAAGun.class, "AAGun", 92, this, 400, 100, false);

        //Register the chunk loader
        ForgeChunkManager.setForcedChunkLoadingCallback(this, new ChunkLoadingHandler());

        //Config
        FMLCommonHandler.instance().bus().register(INSTANCE);
        //Starting the EventListener
        new PlayerDeathEventListener();
        new PlayerLoginEventListener();
        new VanillaExplosionEventListener();
        new BulletChunkEventListener();
        //new PlayerAttackVehicleEventListener();
        new ServerTickEvent();
        log("Loading complete.");
    }

    /**
     * The mod post-initialisation method
     */
    @EventHandler
    public void postInit(FMLPostInitializationEvent event) throws Exception {
        packetHandler.postInitialise();

        hooks.hook();

        FMLCommonHandler.instance().bus().register(new SyncEventHandler());
		/*
		isICBMSentryLoaded = Loader.instance().isModLoaded("ICBM|Sentry");

		log("ICBM hooking complete.");
		*/

        FlansMod.log("Starting gunbox mapping.");
        for (BlockGunBox box : gunBoxBlocks) {
            for (GunPage page : box.type.gunPages) {
                for (GunBoxEntry entry : page.gunList) {
                    try {
                        if (entry.type != null) {
                            IGunboxDescriptionable item = getGunBoxItem(entry.type);

                            if (item != null) {
                                item.setOriginGunBox(box.getLocalizedName());
                            }
                        }
                        if (!entry.isAmmoNullOrEmpty()) {
                            for (GunBoxEntry ammoEntry : entry.ammoEntryList) {
                                IGunboxDescriptionable item = getGunBoxItem(ammoEntry.type);

                                if (item != null) {
                                    item.setOriginGunBox(box.getLocalizedName());
                                }
                            }
                        }
                    } catch (Exception e) {
                        if (FlansMod.printDebugLog) {
                            FlansMod.log("A gunbox entry appears to be null");
                            e.printStackTrace();
                        }
                    }
                }
            }
        }
        FlansMod.log("Finished gunbox mapping.");
    }

    @EventHandler
    public void loadComplete(FMLLoadCompleteEvent event) {
        proxy.onLoadComplete();
    }

    @SubscribeEvent
    public void playerDrops(PlayerDropsEvent event) {
        for (int i = event.drops.size() - 1; i >= 0; i--) {
            EntityItem ent = event.drops.get(i);
            InfoType type = InfoType.getType(ent.getEntityItem());
            if (type != null && !type.canDrop)
                event.drops.remove(i);
        }
    }

    @SubscribeEvent
    public void playerDrops(ItemTossEvent event) {
        InfoType type = InfoType.getType(event.entityItem.getEntityItem());
        if (type != null && !type.canDrop)
            event.setCanceled(true);
    }

    /**
     * Teams command register method
     */
    @EventHandler
    public void registerCommand(FMLServerStartedEvent e) {
        CommandHandler handler = ((CommandHandler) FMLCommonHandler.instance().getSidedDelegate().getServer().getCommandManager());
        handler.registerCommand(new CommandTeams());
    }

    @SubscribeEvent
    public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent eventArgs) {
        if (eventArgs.modID.equals(MODID))
            syncConfig();
    }

    @SubscribeEvent
    public void onLivingSpecialSpawn(LivingSpawnEvent.CheckSpawn event) {
        int chance = event.world.rand.nextInt(101);

        if (chance < armourSpawnRate && (event.entityLiving instanceof EntityZombie || event.entityLiving instanceof EntitySkeleton)) {
            if (event.world.rand.nextBoolean() && ArmourType.armours.size() > 0) {
                //Give a completely random piece of armour
                ArmourType armour = ArmourType.armours.get(event.world.rand.nextInt(ArmourType.armours.size()));
                if (armour != null && armour.type != 2)
                    event.entityLiving.setCurrentItemOrArmor(armour.type + 1, new ItemStack(armour.item));
            } else if (Team.teams.size() > 0) {
                //Give a random set of armour
                Team team = Team.teams.get(event.world.rand.nextInt(Team.teams.size()));
                if (team.hat != null)
                    event.entityLiving.setCurrentItemOrArmor(1, team.hat.copy());
                if (team.chest != null)
                    event.entityLiving.setCurrentItemOrArmor(2, team.chest.copy());
                //if(team.legs != null)
                //	event.entityLiving.setCurrentItemOrArmor(3, team.legs.copy());
                if (team.shoes != null)
                    event.entityLiving.setCurrentItemOrArmor(4, team.shoes.copy());
            }
        }
    }

    @SubscribeEvent
    public void onAnvilUsedEvent(AnvilUpdateEvent e) {
        if (e.left != null && e.left.getItem() instanceof ItemTeamArmour && armourEnchantability == 0 && e.right != null) {
            e.setCanceled(true);
        }
    }

    /**
     * Reads type files from all content packs
     *
     * @deprecated Use {@link ContentManager#loadContent()}.
     */
    @Deprecated
    private void getTypeFiles(List<File> contentPacks) {
        for (File contentPack : contentPacks) {
            if (contentPack.isDirectory()) {
                File mainConfig = new File(contentPack, "pack.txt");
                if (mainConfig.exists()) {
                    try {
                        BufferedReader reader = new BufferedReader(new FileReader(mainConfig));

                    } catch (IOException e) {
                        FlansMod.logger.error("Could not read pack configuration", e);
                    }
                }

                for (EnumType typeToCheckFor : EnumType.values()) {
                    for (String folderName : typeToCheckFor.folderNames) {
                        File typesDir = new File(contentPack, "/" + folderName + "/");
                        if (!typesDir.exists())
                            continue;

                        for (File file : typesDir.listFiles()) {
                            try {
                                BufferedReader reader = new BufferedReader(new FileReader(file));
                                String[] splitName = file.getName().split("/");
                                TypeFile typeFile = new TypeFile(typeToCheckFor, splitName[splitName.length - 1].split("\\.")[0], contentPack.getName());
                                for (; ; ) {
                                    String line;
                                    try {
                                        line = reader.readLine();
                                    } catch (Exception e) {
                                        break;
                                    }
                                    if (line == null)
                                        break;
                                    typeFile.lines.add(line);
                                }
                                reader.close();
                            } catch (IOException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }
            } else {
                try {
                    ZipFile zip = new ZipFile(contentPack);
                    ZipInputStream zipStream = new ZipInputStream(new FileInputStream(contentPack));
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zipStream));
                    ZipEntry zipEntry;
                    do {
                        zipEntry = zipStream.getNextEntry();
                        if (zipEntry == null)
                            continue;
                        TypeFile typeFile = null;
                        for (EnumType type : EnumType.values()) {
                            for (String folderName : type.folderNames) {
                                if (zipEntry.getName().startsWith(folderName + "/") && zipEntry.getName().split(folderName + "/").length > 1 && zipEntry.getName().split(folderName + "/")[1].length() > 0) {
                                    String[] splitName = zipEntry.getName().split("/");
                                    typeFile = new TypeFile(type, splitName[splitName.length - 1].split("\\.")[0], contentPack.getName());
                                }
                            }
                        }
                        if (typeFile == null) {
                            continue;
                        }
                        for (; ; ) {
                            String line;
                            try {
                                line = reader.readLine();
                            } catch (Exception e) {
                                break;
                            }
                            if (line == null)
                                break;
                            typeFile.lines.add(line);
                        }
                    }
                    while (zipEntry != null);
                    reader.close();
                    zip.close();
                    zipStream.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    /**
     * Reads Flan content packs.
     *
     * @param event Forge PreInitialization event.
     * @deprecated Use {@link ContentManager#loadContent()} instead.
     */
    @Deprecated
    private void readContentPacks(FMLPreInitializationEvent event) {
        // Icons, Skins, Models
        // Get the classloader in order to load the images
        ClassLoader classloader = (net.minecraft.server.MinecraftServer.class).getClassLoader();
        Method method;
        try {
            method = (java.net.URLClassLoader.class).getDeclaredMethod("addURL", java.net.URL.class);
            method.setAccessible(true);
        } catch (Exception e) {
            log("Failed to get class loader. All content loading will now fail.");
            if (FlansMod.printStackTrace) {
                e.printStackTrace();
            }
            return;
        }

        List<File> contentPacks = proxy.getContentList(method, classloader);

        if (!event.getSide().equals(Side.CLIENT)) {
            //Gametypes (Server only)

        }

        getTypeFiles(contentPacks);

        for (EnumType type : EnumType.values()) {
            Class<? extends InfoType> typeClass = type.getTypeClass();
            for (TypeFile typeFile : TypeFile.files.get(type)) {
                try {
                    if (!(typeFile.lines.size() == 0)) {
                        InfoType infoType = (typeClass.getConstructor(TypeFile.class).newInstance(typeFile));
                        infoType.read(typeFile);
                        if (infoType.shortName != null) {
                            if (!infoType.createItem) {
                                Sync.addHash(typeFile.lines.toString(), infoType.shortName);
                                continue;
                            }
                            switch (type) {
                                case bullet:
                                    if (!((BulletType) infoType).internalProjectile)
                                        bulletItems.add(ItemCompat.setUnlocalizedName(new ItemBullet((BulletType) infoType), infoType.shortName));
                                    break;
                                case attachment:
                                    attachmentItems.add(ItemCompat.setUnlocalizedName(new ItemAttachment((AttachmentType) infoType), infoType.shortName));
                                    break;
                                case gun: {
                                    gunItems.add(ItemCompat.setUnlocalizedName(new ItemGun((GunType) infoType), infoType.shortName));
                                    break;
                                }
                                case grenade:
                                    grenadeItems.add(ItemCompat.setUnlocalizedName(new ItemGrenade((GrenadeType) infoType), infoType.shortName));
                                    break;
                                case part:
                                    partItems.add(ItemCompat.setUnlocalizedName(new ItemPart((PartType) infoType), infoType.shortName));
                                    break;
                                case plane:
                                    planeItems.add(ItemCompat.setUnlocalizedName(new ItemPlane((PlaneType) infoType), infoType.shortName));
                                    break;
                                case vehicle:
                                    vehicleItems.add(ItemCompat.setUnlocalizedName(new ItemVehicle((VehicleType) infoType), infoType.shortName));
                                    break;
                                case aa:
                                    aaGunItems.add(ItemCompat.setUnlocalizedName(new ItemAAGun((AAGunType) infoType), infoType.shortName));
                                    break;
                                case mechaItem:
                                    mechaToolItems.add(ItemCompat.setUnlocalizedName(new ItemMechaAddon((MechaItemType) infoType), infoType.shortName));
                                    break;
                                case mecha:
                                    mechaItems.add(ItemCompat.setUnlocalizedName(new ItemMecha((MechaType) infoType), infoType.shortName));
                                    break;
                                case tool:
                                    toolItems.add(ItemCompat.setUnlocalizedName(new ItemTool((ToolType) infoType), infoType.shortName));
                                    break;
                                case box:
                                    gunBoxBlocks.add((BlockGunBox) new BlockGunBox((GunBoxType) infoType).setBlockName(infoType.shortName));
                                    break;
                                case armour:
                                    armourItems.add(ItemCompat.setUnlocalizedName(new ItemTeamArmour((ArmourType) infoType), infoType.shortName));
                                    break;
                                case armourBox:
                                    armourBoxBlocks.add((BlockArmourBox) new BlockArmourBox((ArmourBoxType) infoType).setBlockName(infoType.shortName));
                                    break;
                                case playerClass:
                                case team:
                                    break;
                                case block:
                                    breakableBlocks.add(BlockFactory.createBlock((BlockType) infoType));
                                    break;
                                default:
                                    log("Unrecognized type for " + infoType.shortName);
                                    break;
                            }
                            infoType.applyCreativeCategory();
                            Sync.addHash(typeFile.lines.toString(), infoType.shortName);
                        }

                    }
                } catch (Exception e) {
                    log("Failed to add " + type.name() + " : " + typeFile.name);
                    if (FlansMod.printStackTrace) {
                        e.printStackTrace();
                    }
                }
            }
            log("Loaded " + type.name() + ".");
        }
        Sync.getUnifiedHash();
        Team.spectators = spectators;
    }

    public static IGunboxDescriptionable getGunBoxItem(InfoType item) {
        if (item instanceof GunType) {
            for (ItemGun gitem : gunItems) {
                if (Objects.equals(gitem.type.shortName, item.shortName)) {
                    return gitem;
                }
            }
        } else if (item instanceof BulletType) {
            for (ItemBullet bitem : bulletItems) {
                if (Objects.equals(bitem.type.shortName, item.shortName)) {
                    return bitem;
                }
            }
        }

        return null;
    }

    public static PacketHandler getPacketHandler() {
        return packetHandler;
    }

    private static void removeObsoleteFiringSmokeConfigs() {
        boolean removed = configFile.getCategory(Configuration.CATEGORY_GENERAL)
                .remove("Enable Gun Firing Smoke") != null;
        removed |= configFile.getCategory(Configuration.CATEGORY_GENERAL)
                .remove("Enable Ballistic Dust Smoke") != null;
        if (removed) {
            configFile.save();
        }
    }

    /*FORMATS
    ConfigInteger = configFile.getInt("Config Integer", Configuration.CATEGORY_GENERAL, ConfigInteger, 0, Integer.MAX_VALUE, "An Integer!");
    ConfigString = configFile.getString("Config String", Configuration.CATEGORY_GENERAL, ConfigString, "A String!");
    ConfigBoolean = configFile.getBoolean("Config Boolean", Configuration.CATEGORY_GENERAL, ConfigBoolean, "A Boolean!");
    */
    private static void loadScopeZoomScrollSpeed() {
        scopeZoomScrollSpeed = configFile.getInt(SCOPE_ZOOM_SCROLL_SPEED_KEY, Configuration.CATEGORY_GENERAL,
                DEFAULT_SCOPE_ZOOM_SCROLL_SPEED, MIN_SCOPE_ZOOM_SCROLL_SPEED, MAX_SCOPE_ZOOM_SCROLL_SPEED,
                "Wheel speed for changing scope magnification. At 100 percent, four wheel steps cover the optic's range.");
    }

    public static void syncConfig() {
        removeObsoleteFiringSmokeConfigs();
        showJoinMessage = configFile.getBoolean("Show FMUR Join Message", Configuration.CATEGORY_GENERAL, true,
                "Show the FMUR credits message when a player joins. Controlled by the server or the local game in singleplayer.");
        //Teams/Advanced Settings
        printDebugLog = configFile.getBoolean("Print Debug Log", "Teams/advanced settings", printDebugLog, "");
        printStackTrace = configFile.getBoolean("Print Stack Trace", "Teams/advanced settings", printStackTrace, "");
        enableWGCoreIntegration = configFile.getBoolean("EnableWGCoreIntegration", Configuration.CATEGORY_GENERAL, enableWGCoreIntegration, "Use WGCore protections when WGCore is installed. FMUR uses native behavior when disabled or WGCore is absent.");
        noticeSpawnKillTime = configFile.getInt("NoticeSpawnKillTime", "Teams/advanced settings", 10, 0, 600, "Min");
        TeamsManager.bulletSnapshotMin = configFile.getInt("BltSS_Min", "Teams/advanced settings", 0, 0, 1000, "Min");
        TeamsManager.bulletSnapshotDivisor = configFile.getInt("BltSS_Divisor", "Teams/advanced settings", 50, 0, 1000, "Divisor");
        TeamsManager.bulletSnapshotMax = configFile.getInt("BltSS_Max", "Teams/advanced settings", 250, 0, 1000, "Maximum player rewind in milliseconds");

        //Server/Gameplay Settings (Server-client synced)
        gunCarryLimitEnable = configFile.getBoolean("gunCarryLimitEnable", "Gameplay Settings (synced)", gunCarryLimitEnable, "Enable a soft limit to hotbar weapons, applies slowness++ when >= limit");
        gunCarryLimit = configFile.getInt("gunCarryLimit", "Gameplay Settings (synced)", 3, 2, 9, "Set the soft carry limit for guns(2-9)");
        bulletGuiEnable = configFile.getBoolean("Enable bullet HUD", "Gameplay Settings (synced)", bulletGuiEnable, "Enable bullet gui");
        hitCrossHairEnable = configFile.getBoolean("Enable hitmarkers", "Gameplay Settings (synced)", hitCrossHairEnable, "");
        realisticRecoil = configFile.getBoolean("Enable realistic recoil", "Gameplay Settings (synced)", realisticRecoil, "Changes recoil to be more realistic.");
        enableSightDownwardMovement = configFile.getBoolean("Enable downward movement of the sight after shot", "Gameplay Settings (synced)", enableSightDownwardMovement, "Enable downward movement of the sight after shot.");
        crosshairEnable = configFile.getBoolean("Enable crosshairs", "Gameplay Settings (synced)", crosshairEnable, "Enable default crosshair");
        breakableArmor = configFile.getInt("breakableArmor", "Gameplay Settings (synced)", 0, 0, 2, "0 = Non-breakable, 1 = All breakable, 2 = Refer to armor config");
        defaultArmorDurability = configFile.getInt("defaultArmorDurability", "Gameplay Settings (synced)", 500, 1, 10000, "Default durability if breakable = 1");
        addGunpowderRecipe = configFile.getBoolean("Gunpowder Recipe", "Gameplay Settings (synced)", addGunpowderRecipe, "Whether or not to add the extra gunpowder recipe (3 charcoal + 1 lightstone)");
        armourSpawnRate = configFile.getInt("ArmourSpawnRate", "Gameplay Settings (synced)", 20, 0, 100, "The rate of Zombie or Skeleton to spawn equipped with armor. [0=0%, 100=100%]");
        armourEnchantability = configFile.getInt("ArmourEnchantability", "Gameplay Settings (synced)", 0, 0, 25, "The quality of enchantments recieved for the same level of XP 0=UnEnchantable 25=Gold armor");
        kickNonMatchingHashes = configFile.getBoolean("KickNonMatchingHashes", "Gameplay Settings (synced)", kickNonMatchingHashes, "Wether to kick clients connected to a dedicated server with non-identical packs.");
        disableSprintHipFireByDefault = configFile.getBoolean("DisableSprintHipFireByDefault", "Gameplay Settings (synced)", disableSprintHipFireByDefault, "Wether to disallow players to fire the gun when sprinting and not aiming by default (content packs override).");
        useNewPenetrationSystem = configFile.getBoolean("UseNewPenetrationSystem", "Gameplay Settings (synced)", useNewPenetrationSystem, "Whether to use new penetration system (only content packs designed to work with this system will work as intended with this on).");
        explosionBlockDestructionEnabled = configFile.getBoolean("Enable Explosion Block Destruction", "Gameplay Settings (synced)", explosionBlockDestructionEnabled, "Master switch for block destruction from FMUR explosions. Entity damage, sounds, and particles are unchanged.");
        gunsInDeadPartsWork = configFile.getBoolean("GunsInDeadPartsStillWork", "Gameplay Settings (synced)", gunsInDeadPartsWork, "Wether passenger guns should still work after the part of the vehicle they are on dies.");
        showDistanceInKillMessage = configFile.getBoolean("ShowDistanceInKillMessage", "Gameplay Settings (synced)", showDistanceInKillMessage, "List distance between killer and killed in kill message.");
        driveableHitboxes = configFile.getBoolean("Driveable hitboxes", "Gameplay Settings (synced)", driveableHitboxes, "Make a hitbox for the main driveable entity.");
        driveableUpdateRange = configFile.getFloat("Driveable update range", "Gameplay Settings (synced)", driveableUpdateRange, 0, 1000, "Range in blocks for vehicles and planes to be updated.");
        playerLodDistance = configFile.getInt("Player LOD distance", "Player LOD", 512, 0, 1024,
                "Server-authoritative distant player range in blocks. 0 disables player LODs. Requires matching FMUR clients; WGMap supplies distant terrain masking.");
        reloadOnRightClick = configFile.getBoolean("Reload on right click", "Gameplay Settings (synced)", reloadOnRightClick, "Whether to reload a gun using right click, forces use of R.");
        defaultADSSpreadMultiplier = configFile.getFloat("Default ADS Spread Modifier", "Gameplay Settings (synced)", defaultADSSpreadMultiplier, 0, 10, "Modifier for spread when the player is aiming.");
        defaultADSSpreadMultiplierShotgun = configFile.getFloat("Default ADS Spread Modifier (Shotguns)", "Gameplay Settings (synced)", defaultADSSpreadMultiplierShotgun, 0, 10, "Modifier for spread when the player is aiming. (Multishot guns only).");
        seatCollisions = configFile.getBoolean("Seat Collisions", "Gameplay Settings (synced)", seatCollisions, "Whether seats should collide with the world. Prevents plane glitching through walls.");
        showMuzzleFlashParticlesDefault = configFile.getBoolean("Muzzle Flash Particles Default (Synced)", "Gameplay Settings (synced)", showMuzzleFlashParticlesDefault, "Enable muzzle flash particles by default. Gun configs can override.");
        showFlashesWhenWounded = configFile.getBoolean("Flashes when player wounded (Synced)", "Gameplay Settings (synced)", showFlashesWhenWounded, "Should show red overlay when player has been wounded?");
        playerCorpsesEnabled = configFile.getBoolean("Enable player corpses", "Gameplay Settings (synced)", playerCorpsesEnabled, "Store a dead player's items in a lootable body.");
        corpseLifetimeSeconds = configFile.getInt("Corpse lifetime seconds", "Gameplay Settings (synced)", corpseLifetimeSeconds, 1, 600, "Seconds of world time (20 ticks each) before a body drops its remaining items. Server downtime pauses the timer.");

        //Client Side Settings
        armsEnable = configFile.getBoolean("Enable Arms", Configuration.CATEGORY_GENERAL, armsEnable, "Enable arms rendering");
        casingEnable = configFile.getBoolean("Enable casings", Configuration.CATEGORY_GENERAL, casingEnable, "Enable bullet casing ejections");
        scopeSensitivityMultiplier = configFile.getFloat("Scope Sensitivity Multiplier", Configuration.CATEGORY_GENERAL, scopeSensitivityMultiplier, 0.1F, 4.0F, "Multiplier for mouse sensitivity while looking through magnified scopes. 1.0 preserves the previous sensitivity; 1.33 is 33% faster.");
        loadScopeZoomScrollSpeed();
        pipRenderingMode = configFile.getInt("PiP Rendering Mode", Configuration.CATEGORY_GENERAL, 0, 0, 2, "0: Automatic, 1: Performance (lightweight), 2: Quality (supported shader camera, with lightweight fallback).");
        hdHitCrosshair = configFile.getBoolean("Enable HD hit marker", Configuration.CATEGORY_GENERAL, hdHitCrosshair, "");
        addAllPaintjobsToCreative = configFile.getBoolean("Add All Paintjobs To Creative", Configuration.CATEGORY_GENERAL, addAllPaintjobsToCreative, "Whether to list all available paintjobs in the Creative menu");
        fancyCrosshair = configFile.getBoolean("Fancy Crosshair", Configuration.CATEGORY_GENERAL, fancyCrosshair, "Change colour of crosshair based on hit. (Red = no penetration, green = full damage, light blue = headshot. Overrides normal colour settings.");
        for (int i = 0; i < hitCrossHairColor.length; i++) {
            final String[] COLOR = new String[]{"Alpha", "Red", "Green", "Blue"};
            hitCrossHairColor[i] = configFile.getFloat("HitCrossHairColor" + COLOR[i], Configuration.CATEGORY_GENERAL, hitCrossHairColor[i], 0.0F, 1.0F,
                    "Hit cross hair color " + COLOR[i]);
        }
        showItemDescriptions = configFile.getBoolean("Enable fancy descriptions", Configuration.CATEGORY_GENERAL, showItemDescriptions, "Whether to show fancy item descriptions. These can be shown by pressing shift on an item ingame.");

        if (configFile.hasChanged())
            configFile.save();
    }

    public static void syncConfig(Side side) {
        removeObsoleteFiringSmokeConfigs();
        showJoinMessage = configFile.getBoolean("Show FMUR Join Message", Configuration.CATEGORY_GENERAL, true,
                "Show the FMUR credits message when a player joins. Controlled by the server or the local game in singleplayer.");
        //Teams/Advanced Settings
        printDebugLog = configFile.getBoolean("Print Debug Log", "Teams/advanced settings", printDebugLog, "");
        printStackTrace = configFile.getBoolean("Print Stack Trace", "Teams/advanced settings", printStackTrace, "");
        enableWGCoreIntegration = configFile.getBoolean("EnableWGCoreIntegration", Configuration.CATEGORY_GENERAL, enableWGCoreIntegration, "Use WGCore protections when WGCore is installed. FMUR uses native behavior when disabled or WGCore is absent.");
        noticeSpawnKillTime = configFile.getInt("NoticeSpawnKillTime", "Teams/advanced settings", 10, 0, 600, "Min");
        TeamsManager.bulletSnapshotMin = configFile.getInt("BltSS_Min", "Teams/advanced settings", 0, 0, 1000, "Min");
        TeamsManager.bulletSnapshotDivisor = configFile.getInt("BltSS_Divisor", "Teams/advanced settings", 50, 0, 1000, "Divisor");
        TeamsManager.bulletSnapshotMax = configFile.getInt("BltSS_Max", "Teams/advanced settings", 250, 0, 1000, "Maximum player rewind in milliseconds");

        //Server/Gameplay Settings (Server-client synced)
        gunCarryLimitEnable = configFile.getBoolean("gunCarryLimitEnable", "Gameplay Settings (synced)", gunCarryLimitEnable, "Enable a soft limit to hotbar weapons, applies slowness++ when >= limit");
        gunCarryLimit = configFile.getInt("gunCarryLimit", "Gameplay Settings (synced)", 3, 2, 9, "Set the soft carry limit for guns(2-9)");
        bulletGuiEnable = configFile.getBoolean("Enable bullet HUD", "Gameplay Settings (synced)", bulletGuiEnable, "Enable bullet gui");
        hitCrossHairEnable = configFile.getBoolean("Enable hitmarkers", "Gameplay Settings (synced)", hitCrossHairEnable, "");
        realisticRecoil = configFile.getBoolean("Enable realistic recoil", "Gameplay Settings (synced)", realisticRecoil, "Changes recoil to be more realistic.");
        enableSightDownwardMovement = configFile.getBoolean("Enable downward movement of the sight after shot", "Gameplay Settings (synced)", enableSightDownwardMovement, "Enable downward movement of the sight after shot.");
        crosshairEnable = configFile.getBoolean("Enable crosshairs", "Gameplay Settings (synced)", crosshairEnable, "Enable default crosshair");
        breakableArmor = configFile.getInt("breakableArmor", "Gameplay Settings (synced)", 0, 0, 2, "0 = Non-breakable, 1 = All breakable, 2 = Refer to armor config");
        defaultArmorDurability = configFile.getInt("defaultArmorDurability", "Gameplay Settings (synced)", 500, 1, 10000, "Default durability if breakable = 1");
        addGunpowderRecipe = configFile.getBoolean("Gunpowder Recipe", "Gameplay Settings (synced)", addGunpowderRecipe, "Whether or not to add the extra gunpowder recipe (3 charcoal + 1 lightstone)");
        armourSpawnRate = configFile.getInt("ArmourSpawnRate", "Gameplay Settings (synced)", 20, 0, 100, "The rate of Zombie or Skeleton to spawn equipped with armor. [0=0%, 100=100%]");
        armourEnchantability = configFile.getInt("ArmourEnchantability", "Gameplay Settings (synced)", 0, 0, 25, "The quality of enchantments recieved for the same level of XP 0=UnEnchantable 25=Gold armor");
        kickNonMatchingHashes = configFile.getBoolean("KickNonMatchingHashes", "Gameplay Settings (synced)", kickNonMatchingHashes, "Wether to kick clients connected to a dedicated server with non-identical packs.");
        disableSprintHipFireByDefault = configFile.getBoolean("DisableSprintHipFireByDefault", "Gameplay Settings (synced)", disableSprintHipFireByDefault, "Wether to disallow players to fire the gun when sprinting and not aiming by default (content packs override).");
        useNewPenetrationSystem = configFile.getBoolean("UseNewPenetrationSystem", "Gameplay Settings (synced)", useNewPenetrationSystem, "Whether to use new penetration system (only content packs designed to work with this system will work as intended with this on).");
        explosionBlockDestructionEnabled = configFile.getBoolean("Enable Explosion Block Destruction", "Gameplay Settings (synced)", explosionBlockDestructionEnabled, "Master switch for block destruction from FMUR explosions. Entity damage, sounds, and particles are unchanged.");
        gunsInDeadPartsWork = configFile.getBoolean("GunsInDeadPartsStillWork", "Gameplay Settings (synced)", gunsInDeadPartsWork, "Wether passenger guns should still work after the part of the vehicle they are on dies.");
        showDistanceInKillMessage = configFile.getBoolean("ShowDistanceInKillMessage", "Gameplay Settings (synced)", showDistanceInKillMessage, "List distance between killer and killed in kill message.");
        driveableHitboxes = configFile.getBoolean("Driveable hitboxes", "Gameplay Settings (synced)", driveableHitboxes, "Make a hitbox for the main driveable entity.");
        driveableUpdateRange = configFile.getFloat("Driveable update range", "Gameplay Settings (synced)", driveableUpdateRange, 0, 1000, "Range in blocks for vehicles and planes to be updated.");
        reloadOnRightClick = configFile.getBoolean("Reload on right click", "Gameplay Settings (synced)", reloadOnRightClick, "Whether to reload a gun using right click, forces use of R.");
        defaultADSSpreadMultiplier = configFile.getFloat("Default ADS Spread Modifier", "Gameplay Settings (synced)", defaultADSSpreadMultiplier, 0, 10, "Modifier for spread when the player is aiming.");
        defaultADSSpreadMultiplierShotgun = configFile.getFloat("Default ADS Spread Modifier (Shotguns)", "Gameplay Settings (synced)", defaultADSSpreadMultiplierShotgun, 0, 10, "Modifier for spread when the player is aiming. (Multishot guns only).");
        seatCollisions = configFile.getBoolean("Seat Collisions", "Gameplay Settings (synced)", seatCollisions, "Whether seats should collide with the world. Prevents plane glitching through walls.");
        showMuzzleFlashParticlesDefault = configFile.getBoolean("Muzzle Flash Particles Default", "Gameplay Settings (synced)", showMuzzleFlashParticlesDefault, "Enable muzzle flash particles by default. Gun configs can override.");
        showFlashesWhenWounded = configFile.getBoolean("Flashes when player wounded (Synced)", "Gameplay Settings (synced)", showFlashesWhenWounded, "Should show red overlay when player has been wounded?");
        playerCorpsesEnabled = configFile.getBoolean("Enable player corpses", "Gameplay Settings (synced)", playerCorpsesEnabled, "Store a dead player's items in a lootable body.");
        corpseLifetimeSeconds = configFile.getInt("Corpse lifetime seconds", "Gameplay Settings (synced)", corpseLifetimeSeconds, 1, 600, "Seconds of world time (20 ticks each) before a body drops its remaining items. Server downtime pauses the timer.");

        //Client Side Settings
        armsEnable = configFile.getBoolean("Enable Arms", Configuration.CATEGORY_GENERAL, armsEnable, "Enable arms rendering");
        casingEnable = configFile.getBoolean("Enable casings", Configuration.CATEGORY_GENERAL, casingEnable, "Enable bullet casing ejections");
        scopeSensitivityMultiplier = configFile.getFloat("Scope Sensitivity Multiplier", Configuration.CATEGORY_GENERAL, scopeSensitivityMultiplier, 0.1F, 4.0F, "Multiplier for mouse sensitivity while looking through magnified scopes. 1.0 preserves the previous sensitivity; 1.33 is 33% faster.");
        loadScopeZoomScrollSpeed();
        pipRenderingMode = configFile.getInt("PiP Rendering Mode", Configuration.CATEGORY_GENERAL, 0, 0, 2, "0: Automatic, 1: Performance (lightweight), 2: Quality (supported shader camera, with lightweight fallback).");
        hdHitCrosshair = configFile.getBoolean("Enable HD hit marker", Configuration.CATEGORY_GENERAL, hdHitCrosshair, "");
        addAllPaintjobsToCreative = configFile.getBoolean("Add All Paintjobs To Creative", Configuration.CATEGORY_GENERAL, addAllPaintjobsToCreative, "Whether to list all available paintjobs in the Creative menu");
        fancyCrosshair = configFile.getBoolean("Fancy Crosshair", Configuration.CATEGORY_GENERAL, fancyCrosshair, "Change colour of crosshair based on hit. (Red = no penetration, green = full damage, light blue = headshot. Overrides normal colour settings.");
        for (int i = 0; i < hitCrossHairColor.length; i++) {
            final String[] COLOR = new String[]{"Alpha", "Red", "Green", "Blue"};
            hitCrossHairColor[i] = configFile.getFloat("HitCrossHairColor" + COLOR[i], Configuration.CATEGORY_GENERAL, hitCrossHairColor[i], 0.0F, 1.0F,
                    "Hit cross hair color " + COLOR[i]);
        }
        showItemDescriptions = configFile.getBoolean("Enable fancy descriptions", Configuration.CATEGORY_GENERAL, showItemDescriptions, "Whether to show fancy item descriptions. These can be shown by pressing shift on an item ingame.");

        if (side.isClient()) {
            String aimTypeInput = configFile.getString("Aim Type", "Input Settings", "hold", "The type of aiming that you want to use 'toggle' or 'hold'");
            AimType aimType = AimType.fromString(aimTypeInput);

            if (aimType != null) {
                FlansModClient.aimType = aimType;
            } else {
                log(String.format("The aim type '%s' does not exist.", aimTypeInput));
                FlansModClient.aimType = AimType.TOGGLE;
            }

            String aimButtonInput = configFile.getString("Aim Button", "Input Settings", "right", "The mouse button used to aim a gun 'left' or 'right'");
            FlanMouseButton aimButtonType = FlanMouseButton.fromString(aimButtonInput);

            if (aimButtonType != null) {
                FlansModClient.aimButton = aimButtonType;
            } else {
                log(String.format("The aim button type '%s' does not exist.", aimTypeInput));
                FlansModClient.aimButton = FlanMouseButton.LEFT;
            }

            String shootButtonInput = configFile.getString("Fire Button", "Input Settings", "left", "The mouse button used to fire a gun 'left' or 'right'");
            FlanMouseButton shootButtonType = FlanMouseButton.fromString(shootButtonInput);

            if (shootButtonType != null) {
                FlansModClient.fireButton = shootButtonType;
            } else {
                log(String.format("The fire button type '%s' does not exist.", aimTypeInput));
                FlansModClient.fireButton = FlanMouseButton.RIGHT;
            }

        }

        if (configFile.hasChanged())
            configFile.save();
    }

    public static void updateBltssConfig(int min, int divisor) {
        updateBltssConfig(min, divisor, TeamsManager.bulletSnapshotMax);
    }

    public static void updateBltssConfig(int min, int divisor, int max) {
        configFile.get("Teams/advanced settings", "BltSS_Min", min).set(min);
        configFile.get("Teams/advanced settings", "BltSS_Divisor", divisor).set(divisor);
        configFile.get("Teams/advanced settings", "BltSS_Max", max).set(max);

        TeamsManager.bulletSnapshotMin = min;
        TeamsManager.bulletSnapshotDivisor = divisor;
        TeamsManager.bulletSnapshotMax = max;
        configFile.save();
    }

    public static void log(Object obj) {
        if (printDebugLog) {
            logger.info(obj.toString());
        }
    }

    public static void log(String format, Object... args) {
        log(String.format(format, args));
    }

    /**
     * Provides a location for a pack name.
     * <p>
     * For example:
     * <code>
     * FlansMod.registerModelLocation("ww2", "com.flansmod.client.model");
     * </code>
     * will set any model name prefixed with "ww2" to be loaded from "com.flansmod.client.model".
     *
     * @param name     Content package name.
     * @param location Fully qualified model location.
     */
    public static void registerModelLocation(String name, String location) {
        modelLocations.put(name, location);
    }

    public static String getModelLocation(String name) {
        return modelLocations.get(name);
    }
}
