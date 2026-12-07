package dev.eterl.client;

import com.mojang.logging.LogUtils;
import dev.eterl.client.modules.ESuperElytraFly;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class Loader extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category ETERL_CATEGORY = new Category("Eterl Standalone");

    @Override
    public void onInitialize() {
        Modules.get().add(new ESuperElytraFly());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(ETERL_CATEGORY);
    }

    @Override
    public String getPackage() {
        return "dev.eterl.client";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("MeteorDevelopment", "meteor-addon-template");
    }
}
