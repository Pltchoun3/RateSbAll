package fr.rate;

import net.minecraft.network.chat.Component;

/** Ajoute un petit texte à la fin de l'étiquette d'un mob, juste avant son affichage. L'étiquette du serveur n'est pas modifiée. */
public final class NameTags {
    private static java.lang.reflect.Field field;
    private static boolean broken;

    private NameTags() {}

    public static void append(Object state, String text) {
        if (broken || text == null) return;
        try {
            if (field == null) field = state.getClass().getField("nameTag");
            if (field.get(state) instanceof Component c) field.set(state, c.copy().append(Component.literal(text)));
        } catch (Throwable t) { // autre version de Minecraft : pas de compteur, mais rien ne plante
            broken = true;
            DropLog.write("COMPTEUR LOOTSHARE impossible : " + t);
        }
    }
}
