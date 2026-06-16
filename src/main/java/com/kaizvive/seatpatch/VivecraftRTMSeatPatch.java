package com.kaizvive.seatpatch;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

@Mod(modid = VivecraftRTMSeatPatch.MODID, name = "Vivecraft RTM Seat Patch", version = "1.0.0",
        acceptableRemoteVersions = "*")
public class VivecraftRTMSeatPatch {

    public static final String MODID = "vrcraftrtmseat";

    private static final double SANITY_LIMIT = 256.0D;

    private static final boolean ROTATE_WITH_VEHICLE = true;

    private static final double YAW_FOLLOW_SIGN = 1.0D;

    private boolean resolved = false;
    private boolean disabled = false;
    private Method mGet;
    private Method mGetHmdPosWorld;
    private Method mSetRoomOrigin;
    private Field fRoomOrigin;
    private Field fLastRoomOrigin;
    private Field fInterpRoomOrigin;

    private boolean rotationAvailable = false;
    private Object vrSettings;
    private Field fVrWorldRotation;
    private Field fWorldRotationRadians;

    private boolean snapSuppressAvailable = false;
    private Field fLastWorldRotation;
    private Field fWorldScale;
    private Field fLastWorldScale;

    private Entity rotPrevVehicle = null;
    private double rotPrevTrainYaw = 0.0D;

    private boolean renderTickActive = false;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance().bus().register(this);
        FMLLog.info("[%s] loaded.", MODID);
    }

    private void resolveVivecraft() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> ovp = Class.forName("com.mtbs3d.minecrift.provider.OpenVRPlayer");
            mGet = ovp.getMethod("get");
            mGetHmdPosWorld = ovp.getMethod("getHMDPos_World");
            mSetRoomOrigin = ovp.getMethod("setRoomOrigin",
                    double.class, double.class, double.class, boolean.class, boolean.class);
            fRoomOrigin = ovp.getField("roomOrigin");
            fLastRoomOrigin = ovp.getField("lastroomOrigin");

            Object er = Minecraft.getMinecraft().entityRenderer;
            if (er != null) {
                fInterpRoomOrigin = er.getClass().getField("interPolatedRoomOrigin");
            }
            FMLLog.info("[%s] Vivecraft detected, patch active.", MODID);
        } catch (Throwable t) {
            disabled = true;
            FMLLog.info("[%s] Vivecraft not found or incompatible build, patch disabled.", MODID);
            return;
        }

        if (ROTATE_WITH_VEHICLE) {
            try {
                Class<?> ovp = Class.forName("com.mtbs3d.minecrift.provider.OpenVRPlayer");
                fWorldRotationRadians = ovp.getField("worldRotationRadians");
                Object mcObj = Minecraft.getMinecraft();
                Field fSettings = mcObj.getClass().getField("vrSettings");
                vrSettings = fSettings.get(mcObj);
                fVrWorldRotation = vrSettings.getClass().getField("vrWorldRotation");
                rotationAvailable = true;
                FMLLog.info("[%s] vehicle yaw-follow enabled.", MODID);

                try {
                    fLastWorldRotation = ovp.getDeclaredField("lastworldRotation");
                    fLastWorldRotation.setAccessible(true);
                    fWorldScale = ovp.getField("worldScale");
                    fLastWorldScale = ovp.getDeclaredField("lastWorldScale");
                    fLastWorldScale.setAccessible(true);
                    snapSuppressAvailable = true;
                } catch (Throwable t2) {
                    snapSuppressAvailable = false;
                    FMLLog.info("[%s] snap-suppress fields not found.", MODID);
                }
            } catch (Throwable t) {
                rotationAvailable = false;
                FMLLog.info("[%s] vehicle yaw-follow unavailable on this build.", MODID);
            }
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        correct(event.renderTickTime, true);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        correct(1.0F, false);
    }

    private void correct(float par1, boolean onframe) {
        resolveVivecraft();
        if (disabled) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        EntityClientPlayerMP player = mc.thePlayer;
        if (player == null) {
            return;
        }
        Entity vehicle = player.ridingEntity;
        if (vehicle == null || !isRtmVehicle(vehicle)) {
            rotPrevVehicle = null;
            renderTickActive = false;
            return;
        }

        try {
            Object vrPlayer = mGet.invoke(null);
            if (vrPlayer == null) {
                return;
            }
            Vec3 roomOrigin = (Vec3) fRoomOrigin.get(vrPlayer);
            if (roomOrigin == null) {
                return;
            }

            boolean doRotation;
            if (onframe) {
                renderTickActive = true;
                doRotation = true;
            } else {
                doRotation = !renderTickActive;
                renderTickActive = false;
            }
            if (doRotation) {
                applyVehicleYawFollow(vrPlayer, vehicle, par1);
            }

            suppressVivecraftSnap(vrPlayer);

            reanchorSeat(vrPlayer, roomOrigin, player, vehicle, par1, onframe);
        } catch (Throwable t) {
            disabled = true;
            FMLLog.warning("[%s] disabling patch after error: %s", MODID, t);
        }
    }

    private void reanchorSeat(Object vrPlayer, Vec3 roomOrigin, EntityClientPlayerMP player,
                             Entity vehicle, float par1, boolean onframe) throws Exception {
        double cx = vehicle.prevPosX + (vehicle.posX - vehicle.prevPosX) * par1;
        double cy = vehicle.prevPosY + (vehicle.posY - vehicle.prevPosY) * par1;
        double cz = vehicle.prevPosZ + (vehicle.posZ - vehicle.prevPosZ) * par1;

        double lxPrev = player.prevPosX - vehicle.prevPosX;
        double lzPrev = player.prevPosZ - vehicle.prevPosZ;
        double lxCurr = player.posX - vehicle.posX;
        double lzCurr = player.posZ - vehicle.posZ;

        double cross = lxPrev * lzCurr - lzPrev * lxCurr;
        double dot = lxPrev * lxCurr + lzPrev * lzCurr;
        double theta = Math.atan2(cross, dot);

        double at = theta * par1;
        double cs = Math.cos(at);
        double sn = Math.sin(at);
        double rxP = lxPrev * cs - lzPrev * sn;
        double rzP = lxPrev * sn + lzPrev * cs;

        double lenPrev = Math.sqrt(lxPrev * lxPrev + lzPrev * lzPrev);
        double lenCurr = Math.sqrt(lxCurr * lxCurr + lzCurr * lzCurr);
        double rx;
        double rz;
        if (lenPrev > 1.0E-6D) {
            double lenT = lenPrev + (lenCurr - lenPrev) * par1;
            double scale = lenT / lenPrev;
            rx = rxP * scale;
            rz = rzP * scale;
        } else {
            rx = lxCurr;
            rz = lzCurr;
        }

        double seatX = cx + rx;
        double seatZ = cz + rz;

        double footOffsetPrev = player.prevPosY + (player.boundingBox.minY - player.posY) - vehicle.prevPosY;
        double footOffsetCurr = player.boundingBox.minY - vehicle.posY;
        double footOffsetY = footOffsetPrev + (footOffsetCurr - footOffsetPrev) * par1;
        double seatFootY = cy + footOffsetY;

        Vec3 hmd = (Vec3) mGetHmdPosWorld.invoke(vrPlayer);
        if (hmd == null) {
            return;
        }
        double deltaX = seatX - hmd.xCoord;
        double deltaZ = seatZ - hmd.zCoord;
        if (Math.abs(deltaX) > SANITY_LIMIT || Math.abs(deltaZ) > SANITY_LIMIT) {
            return;
        }

        double newX = roomOrigin.xCoord + deltaX;
        double newY = seatFootY;
        double newZ = roomOrigin.zCoord + deltaZ;

        mSetRoomOrigin.invoke(vrPlayer, newX, newY, newZ, Boolean.FALSE, onframe ? Boolean.TRUE : Boolean.FALSE);

        if (onframe) {
            if (fLastRoomOrigin != null) {
                Vec3 lastRoom = (Vec3) fLastRoomOrigin.get(vrPlayer);
                if (lastRoom != null) {
                    lastRoom.xCoord = newX;
                    lastRoom.yCoord = newY;
                    lastRoom.zCoord = newZ;
                }
            }
            if (fInterpRoomOrigin != null) {
                Object er = Minecraft.getMinecraft().entityRenderer;
                if (er != null) {
                    Vec3 interp = (Vec3) fInterpRoomOrigin.get(er);
                    if (interp != null) {
                        interp.xCoord = newX;
                        interp.yCoord = newY;
                        interp.zCoord = newZ;
                    }
                }
            }
        }
    }

    private void applyVehicleYawFollow(Object vrPlayer, Entity vehicle, float par1) {
        if (!rotationAvailable || vrSettings == null) {
            return;
        }
        try {
            float dTick = MathHelper.wrapAngleTo180_float(vehicle.rotationYaw - vehicle.prevRotationYaw);
            double trainYaw = vehicle.prevRotationYaw + dTick * par1;

            if (rotPrevVehicle != vehicle) {
                rotPrevVehicle = vehicle;
                rotPrevTrainYaw = trainYaw;
                return;
            }

            double frameDelta = MathHelper.wrapAngleTo180_float((float) (trainYaw - rotPrevTrainYaw));
            rotPrevTrainYaw = trainYaw;
            if (frameDelta == 0.0D) {
                return;
            }

            float cur = fVrWorldRotation.getFloat(vrSettings);
            float next = (float) ((cur + YAW_FOLLOW_SIGN * frameDelta) % 360.0D);
            fVrWorldRotation.setFloat(vrSettings, next);
            if (fWorldRotationRadians != null) {
                fWorldRotationRadians.setFloat(vrPlayer, (float) Math.toRadians(next));
            }
        } catch (Throwable t) {
            rotationAvailable = false;
            FMLLog.warning("[%s] disabling vehicle yaw-follow after error: %s", MODID, t);
        }
    }

    private void suppressVivecraftSnap(Object vrPlayer) {
        if (!snapSuppressAvailable || vrSettings == null) {
            return;
        }
        try {
            float wr = fVrWorldRotation.getFloat(vrSettings);
            fLastWorldRotation.setFloat(vrPlayer, (float) Math.toRadians(wr));
            float ws = fWorldScale.getFloat(vrPlayer);
            fLastWorldScale.setFloat(vrPlayer, ws);
        } catch (Throwable t) {
            snapSuppressAvailable = false;
            FMLLog.warning("[%s] disabling snap-suppress after error: %s", MODID, t);
        }
    }

    private boolean isRtmVehicle(Entity entity) {
        Class<?> c = entity.getClass();
        while (c != null) {
            if (c.getName().startsWith("jp.ngt.rtm")) {
                return true;
            }
            c = c.getSuperclass();
        }
        return false;
    }
}
