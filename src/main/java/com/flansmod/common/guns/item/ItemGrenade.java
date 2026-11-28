package com.flansmod.common.guns.item;

import com.flansmod.common.FlansMod;
import com.flansmod.common.NtmDoorCompatibility;
import com.flansmod.common.PlayerData;
import com.flansmod.common.PlayerHandler;
import com.flansmod.common.guns.EntityBullet;
import com.flansmod.common.guns.EntityGrenade;
import com.flansmod.common.guns.EntityShootable;
import com.flansmod.common.guns.type.GrenadeType;
import com.flansmod.common.tools.ItemTool;
import com.flansmod.common.types.IFlanItem;
import com.flansmod.common.types.InfoType;
import com.flansmod.common.vector.Vector3f;
import com.google.common.collect.Multimap;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class ItemGrenade extends ItemShootable implements IFlanItem
{
	public static final int THROW_ANIMATION_TICKS = 40;
	public static final int THROW_PIN_PULL_TICKS = 4;
	public static final int THROW_RELEASE_TICKS = 20;
	public GrenadeType type;

	public int getThrowAnimationTicks() {
		return usesChargeThrow() ? 12 : THROW_ANIMATION_TICKS;
	}

	public int getThrowReleaseTicks() {
		return usesChargeThrow() ? 4 : THROW_RELEASE_TICKS;
	}

	public boolean usesChargeThrow() {
		return "c4cn".equals(type.shortName) || ItemTool.IED.equals(type.shortName);
	}
	
	public ItemGrenade(GrenadeType t) 
	{
		super(t);
		type = t;
		type.item = this;
		setCreativeTab(FlansMod.tabFlanGadgets);
	}

	@SuppressWarnings("unchecked")
	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean b) {
		if (FlansMod.showItemDescriptions) {
			KeyBinding shift = Minecraft.getMinecraft().gameSettings.keyBindSneak;

			if (!type.packName.isEmpty()) {
				lines.add("\u00a7o" + type.packName);
			}
			if (type.description != null) {
				Collections.addAll(lines, type.description.split("_"));
			}
			//Reveal all the bullet stats when holding down the sneak key
			if (!GameSettings.isKeyDown(shift)) {
				lines.add("Hold \u00a7b\u00a7o" + GameSettings.getKeyDisplayString(shift.getKeyCode())
						+ "\u00a7r\u00a77 to view more stats");
			} else {
				lines.add("");
				lines.add("\u00a79Base damage multiplier" + "\u00a77: " + roundFloat(type.damageVsLiving, 2));
				lines.add("\u00a79Melee damage" + "\u00a77: " + roundFloat(type.meleeDamage, 2));
				if(type.fuse > 0) {
					lines.add("\u00a79Fuse delay" + "\u00a77: " + type.fuse / 20 + "s");
				}
				lines.add("\u00a79Bounciness" + "\u00a77: " + roundFloat(type.bounciness, 2));
				if (type.explosionRadius > 0) {
					lines.add("\u00a79Explosion radius" + "\u00a77: " + roundFloat(type.explosionRadius, 2) + "m");
					lines.add("\u00a79Block destruction power" + "\u00a77: " + roundFloat(type.explosionPower, 2));
				}
				if(type.canBeDestructByAPS) {
					lines.add("\u00a7cDetected by Active Protection System");
				}
				if(type.sticky) {
					lines.add("\u00a7cSticky explosive");
				}
				if(type.remote) {
					lines.add("\u00a7cRemote detonation");
				}
				if(type.motionSensor) {
					lines.add("\u00a7cMotion sensor");
					lines.add("\u00a79Detection range" + "\u00a77: " + roundFloat(type.motionSensorRange, 2) + "m");
					lines.add("\u00a79Detection interval" + "\u00a77: " + type.motionSensorDelay / 20 + "s");
				}
				if(type.flashBang && type.flashDamage > 0) {
					lines.add("\u00a7cFlashbang");
					lines.add("\u00a79Flash radius" + "\u00a77: " + roundFloat(type.flashRange, 2) + "m");
					lines.add("\u00a79Flash duration" + "\u00a77: " + type.flashTime / 20 + "s");
				}
				if(type.isMedicBag) {
					lines.add("\u00a7cMedical kit");
					lines.add("\u00a79Healing radius" + "\u00a77: " + roundFloat(type.medicBagRadius, 2) + "m");
				}
				if(type.isAmmoBag) {
					lines.add("\u00a7cAmmo supply box");
					lines.add("\u00a79Supply radius" + "\u00a77: " + roundFloat(type.ammoBagRadius, 2) + "m");
					lines.add("\u00a79Supply amount" + "\u00a77: " + type.ammoBagUseNum + "*" + type.ammoBagSupplyAmount);
				}
				lines.add("");
			}
		} else {
			if (!type.packName.isEmpty()) {
				lines.add(type.packName);
			}
			if (type.description != null) {
				Collections.addAll(lines, type.description.split("_"));
			}
		}

	}
	
	@Override
    public Multimap getAttributeModifiers(ItemStack stack)
    {
        Multimap multimap = super.getAttributeModifiers(stack);
        multimap.put(SharedMonsterAttributes.attackDamage.getAttributeUnlocalizedName(), new AttributeModifier(field_111210_e, "Weapon modifier", type.meleeDamage, 0));
        return multimap;
    }

	@Override
	public boolean isFull3D()
	{
		return true;
	}
	
	@Override
	public boolean onEntitySwing(EntityLivingBase entityLiving, ItemStack stack)
	{
		return type.meleeDamage == 0;
	}
	
	@Override
	public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world,
								  int x, int y, int z, int side, float hitX, float hitY, float hitZ) {
		if (!type.canThrow || !NtmDoorCompatibility.isDoor(world.getBlock(x, y, z))) {
			return false;
		}
		if (world.isRemote) {
			// Use the normal item-in-air packet before vanilla can send a door activation.
			FlansMod.proxy.useGrenadeWithoutBlock(player, stack);
		}
		return true;
	}

	@Override
	public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player)
	{
		if(player.ridingEntity != null) {
			return stack;
		}
		PlayerData data = PlayerHandler.getPlayerData(player, world.isRemote ? Side.CLIENT : Side.SERVER);
		//If can throw grenade
		if(type.canThrow && player.isEntityAlive() && data != null && data.shootTimeRight <= 0 && data.shootTimeLeft <= 0)
		{
			//Delay the next throw / weapon fire / whatnot
			// Shared client prediction and server enforcement, including slot changes.
			data.shootTimeRight = Math.max(type.throwDelay, getThrowAnimationTicks());
			FlansMod.proxy.onGrenadeThrown(player, stack);
			if (!world.isRemote)
				data.startGrenadeThrow(player, stack);
		}
		return stack;
	}

	/** Called after the server validates the held stack at the animation's release tick. */
	public void releaseThrow(ItemStack stack, World world, EntityPlayer player, PlayerData data)
	{
		if (world.isRemote) return;
		//Create a new grenade entity
		EntityGrenade grenade = new EntityGrenade(world, type, player);
		//Spawn the entity server side
		if(!world.isRemote)
			world.spawnEntityInWorld(grenade);
		//If this can be remotely detonated, add it to the players detonate list
		if(type.remote)
			data.remoteExplosives.add(grenade);
		//Consume an item
		if(!player.capabilities.isCreativeMode)
			stack.stackSize--;
		//Drop an item upon throwing if necessary
		if(type.dropItemOnThrow != null)
		{
			String itemName = type.dropItemOnDetonate;
			int damage = 0;
			if (itemName.contains("."))
			{
				damage = Integer.parseInt(itemName.split("\\.")[1]);
				itemName = itemName.split("\\.")[0];
			}
			ItemStack dropStack = InfoType.getRecipeElement(itemName, damage);
			world.spawnEntityInWorld(new EntityItem(world, player.posX, player.posY, player.posZ, dropStack));
		}
	}
	
	@Override
    @SideOnly(Side.CLIENT)
    public int getColorFromItemStack(ItemStack par1ItemStack, int par2)
    {
    	return type.colour;
    }

	@Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister icon) 
    {
    	itemIcon = icon.registerIcon("FlansMod:" + type.iconPath);
    }
    
	@Override
	public InfoType getInfoType() 
	{
		return type;
	}

	@Override
	public EntityShootable getEntity(World worldObj, Vec3 origin, float yaw,
                                     float pitch, double motionX, double motionY, double motionZ,
                                     EntityLivingBase shooter, float gunDamage, int itemDamage,
                                     InfoType shotFrom) {

		return null;
	}

	@Override
	public EntityShootable getEntity(World worldObj, Vector3f origin,
			Vector3f direction, EntityLivingBase thrower, float spread,
			float damage, float speed, int itemDamage, InfoType shotFrom)
	{
		return getGrenade(worldObj, thrower);
	}

	@Override
	public EntityShootable getEntity(World worldObj, Vec3 origin, float yaw,
			float pitch, EntityLivingBase shooter, float spread, float damage, float speed,
			int itemDamage, InfoType shotFrom) {

		return null;
	}

	@Override
	public EntityShootable getEntity(World worldObj, EntityLivingBase player,
			 float damage, float bulletSpeed, boolean b,
			int itemDamage, InfoType shotFrom , float pitchSpread, float yawSpread)
	{
		return getGrenade(worldObj, player);
	}
	
	public EntityGrenade getGrenade(World world, EntityLivingBase thrower)
	{
		//Create a new grenade entity
		EntityGrenade grenade = new EntityGrenade(world, type, thrower);
		//If this can be remotely detonated, add it to the players detonate list
		if(type.remote && thrower instanceof EntityPlayer)
			PlayerHandler.getPlayerData((EntityPlayer)thrower).remoteExplosives.add(grenade);
		return grenade;
	}

	public float roundFloat(float value, int points) {
		int pow = 10;
		for (int i = 1; i < points; i++)
			pow *= 10;
		float result = value * pow;

		return (float) (int) ((result - (int) result) >= 0.5f ? result + 1 : result) / pow;
	}
}
