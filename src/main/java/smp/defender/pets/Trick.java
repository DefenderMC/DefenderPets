package smp.defender.pets;

/** What a dog can learn. Rolling over needs a body of its own. */
enum Trick {
    SPIN("Spin", 32), JUMP("Jump", 34), PAW("Give Paw", 50), ROLL("Roll Over", 80);
    final String label;
    final int ticks;
    Trick(String label, int ticks) { this.label = label; this.ticks = ticks; }
    String id() { return name().toLowerCase(java.util.Locale.ROOT); }
}
