package com.flansmod.common.teams;

import com.flansmod.common.FlansMod;
import com.flansmod.common.guns.type.AttachmentType;
import com.flansmod.common.guns.type.GunType;
import com.flansmod.common.guns.item.ItemGun;
import com.flansmod.common.paintjob.Paintjob;
import com.flansmod.common.types.InfoType;
import com.flansmod.common.types.TypeFile;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.model.ModelBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PlayerClass extends InfoType
{
	public static List<PlayerClass> classes = new ArrayList<PlayerClass>();
	
	public List<String[]> startingItemStrings = new ArrayList<String[]>();
	public List<ItemStack> startingItems = new ArrayList<ItemStack>();
	private final Set<String> reportedMissingItems = new HashSet<>();
	public boolean horse = false;
	
	/** Override armour. If this is set, then it will override the team armour */
	public ItemStack hat, chest, legs, shoes, face;
	
	public PlayerClass(TypeFile file)
	{
		super(file);
		classes.add(this);
	}
	
	@Override
	protected void read(String[] split, TypeFile file)
	{
		super.read(split, file);
		if (split[0].equals("AddItem"))
		{
			startingItemStrings.add(split);
		}
		if(split[0].equals("SkinOverride"))
			texture = split[1];
		if(split[0].equals("Hat") || split[0].equals("Helmet"))
		{
			if(split[1].equals("None"))
				return;
			for(Item item : FlansMod.armourItems)
			{
				ArmourType armour = ((ItemTeamArmour)item).type;
				if(armour != null && armour.shortName.equals(split[1]))
					hat = new ItemStack(item);
			}
		}
		if(split[0].equals("Chest") || split[0].equals("Top"))
		{
			if(split[1].equals("None"))
				return;
			for(Item item : FlansMod.armourItems)
			{
				ArmourType armour = ((ItemTeamArmour)item).type;
				if(armour != null && armour.shortName.equals(split[1]))
					chest = new ItemStack(item);
			}
		}
		if(split[0].equals("Legs") || split[0].equals("Bottom"))
		{
			if(split[1].equals("None"))
				return;
			for(Item item : FlansMod.armourItems)
			{
				ArmourType armour = ((ItemTeamArmour)item).type;
				if(armour != null && armour.shortName.equals(split[1]))
					legs = new ItemStack(item);
			}
		}
		if(split[0].equals("Shoes") || split[0].equals("Boots"))
		{
			if(split[1].equals("None"))
				return;
			for(Item item : FlansMod.armourItems)
			{
				ArmourType armour = ((ItemTeamArmour)item).type;
				if(armour != null && armour.shortName.equals(split[1]))
					shoes = new ItemStack(item);
			}
		}
		if(split[0].equals("Face"))
		{
			if(split[1].equals("None"))
				return;
			for(Item item : FlansMod.armourItems)
			{
				ArmourType armour = ((ItemTeamArmour)item).type;
				if(armour != null && armour.faceSlot && armour.shortName.equals(split[1]))
					face = new ItemStack(item);
			}
		}
	}

	
	@Override
	protected void preRead(TypeFile file) 
	{
	}
	
	/** This loads the items once for clients connecting to remote servers, since the clients can't tell what attachments a gun has in the GUI and they need to load it at least once */
	@Override
	protected void postRead(TypeFile file) 
	{
		onWorldLoad(null);
	}
	
	/** In the loading phase item IDs are all up in the air and so too are NBT tags regarding ItemStacks 
	 * So to avoid guns with attachments having their attachments replaced with incorrect ones, 
	 * random guns and other silly things, we read the relevant lines here, as the world loads */
	@Override
	public void onWorldLoad(World world)
	{
		if(world != null && world.isRemote)
			return;
		List<String> newMissingItems = new ArrayList<>();
		try
		{
			
			startingItems.clear();
			for(String[] split : startingItemStrings)
			{
				Item matchingItem = null;
				int amount = 1;
				int damage = 0;
				String[] itemNames = split[1].split("\\+");
				String itemName = itemNames[0];
				for(Object object : Item.itemRegistry)
				{
					Item item = (Item)object;
					if(item != null && item.getUnlocalizedName() != null && (item.getUnlocalizedName().equals(itemNames[0]) || (item.getUnlocalizedName().split("\\.").length > 1 && item.getUnlocalizedName().split("\\.")[1].equals(itemNames[0]))))
						matchingItem = item;
				}
				Item caseMatch = null;
				boolean ambiguousCaseMatch = false;
				for(InfoType type : InfoType.infoTypes)
				{
					if (type.item == null)
						continue;
					if (itemName.equals(type.shortName))
						matchingItem = type.item;
					else if (itemName.equalsIgnoreCase(type.shortName))
					{
						ambiguousCaseMatch |= caseMatch != null && caseMatch != type.item;
						caseMatch = type.item;
					}
				}
				if (matchingItem == null && !ambiguousCaseMatch)
					matchingItem = caseMatch;
				if(matchingItem == null)
				{
					if (reportedMissingItems.add(split[1]))
						newMissingItems.add(split[1]);
					continue;
				}
				if(split.length > 2)
				{
					amount = Integer.parseInt(split[2]);
				}				
				if(split.length > 3)
				{
					damage = Integer.parseInt(split[3]);
				}
				ItemStack stack = new ItemStack(matchingItem, amount, damage);
				if(itemNames.length > 1 && matchingItem instanceof ItemGun)
				{
					GunType gunType = ((ItemGun)matchingItem).type;
			    	NBTTagCompound tags = new NBTTagCompound();
			    	NBTTagCompound attachmentTags = new NBTTagCompound();
			    	int genericID = 0;
			    	for(int i = 0; i < itemNames.length - 1; i++)
			    	{
			    		AttachmentType attachment = AttachmentType.getAttachment(itemNames[i + 1]);
			    		if(attachment != null)
			    		{
				    		String tagName = null;
				    		switch(attachment.type)
				    		{
				    			case sights : tagName = "scope"; break;
				    			case barrel : tagName = "barrel"; break;
				    			case stock : tagName = "stock"; break;
				    			case grip : tagName = "grip"; break;
				    			case generic : tagName = "generic_" + genericID++; break;
				    			//  Implement new attachments to classes
							    case accessory: break;
							    case gadget: break;
							    case pump: break;
							    case slide: break;
				    		}
				    		NBTTagCompound specificAttachmentTags = new NBTTagCompound();
				    		new ItemStack(attachment.item).writeToNBT(specificAttachmentTags);
				    		attachmentTags.setTag(tagName, specificAttachmentTags);
			    		}
			    		//Maybe it was a paintjob
			    		else
			    		{
			    			Paintjob paintjob = gunType.getPaintjob(itemNames[i + 1]);
			    			if(paintjob != null)
			    				tags.setString("Paint", paintjob.iconName);
			    		}
			    	}
			    	tags.setTag("attachments", attachmentTags);
			    	stack.stackTagCompound = tags;
				}
				startingItems.add(stack);
			}
		} catch (Exception e)
		{
			FlansMod.log("Interpreting player class file failed.");
			e.printStackTrace();
		}
		if (!newMissingItems.isEmpty())
			FlansMod.logger.warn("Player class {} (pack {}, file {}) skipped unresolved AddItem entries: {}",
					shortName, packName, contentPack, String.join(", ", newMissingItems));
	}
	
	public static PlayerClass getClass(String s)
	{
		for(PlayerClass playerClass : classes)
		{
			if(playerClass.shortName.equals(s))
				return playerClass;
		}
		return null;
	}

	@Override
	public float GetRecommendedScale() 
	{
		return 50.0f;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public ModelBase GetModel() 
	{
		return null;
	}
}
