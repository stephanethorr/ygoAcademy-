package com.ygoacademy.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ygoacademy.AcademyNet;
import com.ygoacademy.logic.Period;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class AcademyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(AcademyNet.View.TYPE, (payload, context) -> {
            JsonObject json = JsonParser.parseString(payload.json()).getAsJsonObject();
            var gui = context.client().gui;
            if (json.has("open")) gui.setScreen(new AcademyScreen(json, Period.valueOf(json.get("open").getAsString())));
            else if (gui.screen() instanceof AcademyScreen screen) screen.receive(json);
        });
        // réponses des commandes envoyées par l'écran : le chat est caché derrière lui
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof AcademyScreen screen) screen.showMessage(message);
        });
    }
}
