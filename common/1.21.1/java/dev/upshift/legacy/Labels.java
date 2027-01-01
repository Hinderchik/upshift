package dev.upshift.legacy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Bare Fabric Loader does not mount mod language packs. Prefer pack
 * translations when available, with bundled labels for standalone installs. */
final class Labels {
    private static final JsonObject EN=load("en_us"), RU=load("ru_ru");

    private static JsonObject load(String locale) {
        try(var stream=Labels.class.getResourceAsStream("/assets/upshift/lang/"+locale+".json")){
            if(stream==null)return new JsonObject();
            return JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
        }catch(IOException e){return new JsonObject();}
    }

    static Component text(String key,Object... values){
        boolean russian="ru_ru".equals(Minecraft.getInstance().getLanguageManager().getSelected());
        var label=russian && RU.has(key)?RU.get(key):EN.get(key);
        return Component.translatableWithFallback(key,label==null?key:label.getAsString(),values);
    }
}
