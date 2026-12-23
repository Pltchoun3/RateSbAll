package fr.rate.core;

import java.util.regex.Pattern;

/** Es-tu dans une party ? Lu dans les messages du chat. */
public final class Party {
    private Party() {}

    private static final Pattern IN = Pattern.compile("^(?:You have joined .+ party!|(?:\\[[^\\]]+\\] )?\\w{1,16} joined the party\\.|You'll be partying with: .+"
            + "|Party Members \\(\\d+\\)|Party Leader: .+|Party Finder > .+ joined the (?:dungeon )?group!.*|Party > .+: .*|Party Leader, .+, summoned you to their server\\.)$");
    private static final Pattern OUT = Pattern.compile("^(?:You left the party\\.|.+ has disbanded the party!|The party was disbanded.*"
            + "|You have been kicked from the party.*|You are not (?:currently )?in a party.*)$");

    private static volatile boolean in;

    public static void onChat(String raw) {
        for (String line : raw.split("\n")) {
            String l = Tracker.clean(line);
            if (IN.matcher(l).matches()) in = true;
            else if (OUT.matcher(l).matches()) in = false;
        }
    }

    public static boolean in() {
        return in;
    }
}
