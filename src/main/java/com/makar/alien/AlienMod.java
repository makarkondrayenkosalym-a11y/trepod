package com.makar.alien;

import com.makar.alien.entity.TripodEntity;
import com.makar.alien.entity.TripodScale;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.Mob;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(AlienMod.MODID)
public final class AlienMod {
    public static final String MODID = "alien";

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);

    public static final RegistryObject<SoundEvent> TRIPOD_HORN = registerSound("tripod_horn");
    public static final RegistryObject<SoundEvent> TRIPOD_STEP = registerSound("tripod_step");
    public static final RegistryObject<SoundEvent> TRIPOD_SERVO = registerSound("tripod_servo");
    public static final RegistryObject<SoundEvent> TRIPOD_HIT = registerSound("tripod_hit");
    public static final RegistryObject<SoundEvent> TRIPOD_SHUTDOWN = registerSound("tripod_shutdown");
    public static final RegistryObject<SoundEvent> TRIPOD_CHARGE = registerSound("tripod_charge");
    public static final RegistryObject<SoundEvent> TRIPOD_HEAT_RAY = registerSound("tripod_heat_ray");

    private static RegistryObject<SoundEvent> registerSound(String name) {
        return SOUND_EVENTS.register(name, () ->
                SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, name)));
    }

    // The entity bounds track the 81-block rendered tower; the walker separately checks its central service core.
    public static final RegistryObject<EntityType<TripodEntity>> TRIPOD = ENTITY_TYPES.register("tripod",
            () -> EntityType.Builder.<TripodEntity>of(TripodEntity::new, MobCategory.MISC)
                    .sized(TripodScale.ENTITY_WIDTH, TripodScale.ENTITY_HEIGHT)
                    .clientTrackingRange(32)
                    .updateInterval(2)
                    .build("tripod"));

    // Keep supplier-based registration: resolving TRIPOD eagerly here caused the 1.1.0 startup crash.
    public static final RegistryObject<Item> TRIPOD_SPAWN_EGG = ITEMS.register("tripod_spawn_egg",
            () -> new ForgeSpawnEggItem(() -> TRIPOD.get(), 0x252F32, 0x42D7C2, new Item.Properties()));

    public AlienMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITY_TYPES.register(modBus);
        ITEMS.register(modBus);
        SOUND_EVENTS.register(modBus);
        modBus.addListener(this::createEntityAttributes);
        modBus.addListener(this::addCreativeTabItems);
        modBus.addListener(this::registerSpawnPlacements);
    }

    private void createEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(TRIPOD.get(), TripodEntity.createAttributes().build());
    }

    private void registerSpawnPlacements(SpawnPlacementRegisterEvent event) {
        event.register(TRIPOD.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mob::checkMobSpawnRules,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(TRIPOD_SPAWN_EGG);
        }
    }
}