package fr.rate.core;

/**
 * Un drop vu dans le chat (ou dans un message [Sacks]).
 * @param prefix début du message en majuscules, ex. "PRAY TO RNGESUS! VERY RARE DROP!" ("" pour un trésor, "SACKS" pour les sacks)
 * @param mf     Magic Find indiquée dans le message, ou -1
 */
public record DropEvent(String activity, String item, long qty, long mf, String prefix, Session session) {
    public boolean rngesus() {
        return prefix.contains("RNGESUS");
    }
}
