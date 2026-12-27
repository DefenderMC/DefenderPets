package smp.defender.pets;

import org.joml.*;

/**
 * How a dog with its own body stands. Only maths. Lengths are 16ths of a block, angles are degrees.
 * drop: how much lower than on straight legs. body: the front up is negative. roll: on its side is 90. legs: front left, front right, back left, back right, forward is negative.
 * low: how much deeper the head is than on a standing neck. nod: the nose down. look: the nose to the left. tilt: the head to the side. tail: up, wag: to the side.
 */
record Pose(float drop, float body, float roll, float fl, float fr, float bl, float br, float nod, float look, float tilt, float tail, float wag, float up, float low) {
    static final int BODY = 0, HEAD = 1, TAIL = 2, LEGS = 3, PARTS = 7;
    static final Pose STAND = new Pose(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 25, 0, 0, 0);

    Pose head(float nod, float look, float tilt) { return new Pose(drop, body, roll, fl, fr, bl, br, this.nod + nod, look, tilt, tail, wag, up, low); }
    Pose legs(float a, float b, float c, float d) { return new Pose(drop, body, roll, fl + a, fr + b, bl + c, br + d, nod, look, tilt, tail, wag, up, low); }
    Pose tail(float up, float side) { return new Pose(drop, body, roll, fl, fr, bl, br, nod, look, tilt, up, side, this.up, low); }
    /** Not quite steady on its feet. */
    Pose lean(float side) { return new Pose(drop, body, roll + side, fl, fr, bl, br, nod, look, tilt, tail, wag, up, low); }
    Pose rock(float turn, float up) { return new Pose(drop, body + turn, roll, fl, fr, bl, br, nod, look, tilt, tail, wag, this.up + up, low); }

    private static float rad(float a) { return (float) java.lang.Math.toRadians(a); }
    /** Where every part is and how it is turned, seen from the feet. */
    Matrix4f[] parts(Kind k) { return parts(k, 1); }
    /** @param size 1, or less while it grows up */
    Matrix4f[] parts(Kind k, float size) {
        Matrix4f m = new Matrix4f().scale(size).translate(0, k.leg - drop + up, k.hip).rotateX(rad(body)).translate(0, 0, -k.hip);
        // Around the middle of the body, not around its feet.
        m.translate(0, k.high / 2, 0).rotateZ(rad(roll));
        Matrix4f[] all = new Matrix4f[PARTS];
        all[BODY] = new Matrix4f(m);
        // The head stays level, whatever the body does.
        all[HEAD] = new Matrix4f(m).translate(0, k.neckUp, k.neckFront).rotateX(rad(-body)).translate(0, -low, 0).rotateX(rad(body)).rotateX(rad(-body)).rotateY(rad(look)).rotateX(rad(nod)).rotateZ(rad(tilt));
        all[TAIL] = new Matrix4f(m).translate(0, k.tailUp, k.tailBack).rotateY(rad(wag)).rotateX(rad(tail));
        float[] a = {fl, fr, bl, br};
        for (int i = 0; i < 4; i++) all[LEGS + i] = new Matrix4f(m).translate(i % 2 == 0 ? k.side : -k.side, -k.high / 2, i < 2 ? k.shoulder : k.hip).rotateX(rad(a[i]));
        return all;
    }

    /** What is different about each kind. The same numbers as in pack/make_dogs.py. */
    enum Kind {
        LAB("lab", "Labrador", 7, 7, 2.2f, 4.7f, -4.6f, 3.2f, 7.2f, 2.5f, -7, 3.6f, 45, 6.1f, 4.4f),
        HUSKY("husky", "Husky", 7.5f, 7, 2.3f, 4.4f, -4.4f, 3.4f, 6.8f, 3, -6.6f, 3.8f, 45, 6.5f, 4.6f),
        DACHS("dachs", "Dachshund", 3.3f, 5.2f, 1.8f, 5.8f, -6.1f, 2.8f, 8.4f, 1.5f, -8, 2.9f, 11, 2.4f, 3.4f),
        // The same dogs as puppies: a big head, short legs with big paws, and hardly a tail.
        PUP("pup", "Labrador puppy", 2.7f, 4.6f, 1.6f, 2.3f, -2.3f, 1.3f, 3.5f, 1.5f, -4, 2.9f, 26, 2.1f, 2),
        HUSKY_PUP("huskypup", "Husky puppy", 2.9f, 4.8f, 1.7f, 2.3f, -2.3f, 1.5f, 3.5f, 1.7f, -3.9f, 3, 26, 2.2f, 2.2f),
        DACHS_PUP("dachspup", "Dachshund puppy", 1.7f, 3.7f, 1.4f, 3.2f, -3.4f, 1.3f, 4.6f, 1, -5, 2.3f, 12, 1.3f, 1.7f);

        final String id, label;
        final boolean small;
        final float leg, high, side, shoulder, hip, neckUp, neckFront, tailUp, tailBack;
        /** On its behind with the front legs straight, flat with the front legs to the front, the same with the head on the paws, on its side, on its back. */
        final Pose sit, lie, sleep, flank, back;
        /** Looks up from sitting, front down and tail up, on its hind legs, scratching the ground. */
        final Pose beg, bow, hop, dig;
        Kind(String id, String label, float leg, float high, float side, float shoulder, float hip, float neckUp, float neckFront, float tailUp, float tailBack, float half, float slope, float down, float deep) {
            this.id = id; this.label = label; this.leg = leg; this.high = high; this.side = side; this.shoulder = shoulder; this.hip = hip; this.neckUp = neckUp; this.neckFront = neckFront; this.tailUp = tailUp; this.tailBack = tailBack;
            boolean husky = id.startsWith("husky");
            small = id.endsWith("pup");
            float curl = husky ? 20 : 0, behind = slope - 87;
            sit = new Pose(down, -slope, 0, slope, slope, behind, behind, 0, 0, 0, slope * 0.62f + curl, 0, 0, 0);
            lie = new Pose(leg - 0.9f, 0, 0, -84, -84, -80, -80, 0, 0, 0, curl - 8, 12, 0, 0);
            sleep = new Pose(leg - 0.9f, 0, 0, -84, -84, -80, -80, 7, 0, 0, curl - 8, 30, 0, deep);
            flank = new Pose(leg + high / 2 - half, 0, 84, -24, -6, -20, 10, 4, 0, 0, curl - 4, 0, 0, 1);
            back = new Pose(leg - 0.3f, 0, 176, -34, -20, 24, 40, 0, 0, 0, curl, 0, 0, neckUp + 2.8f);
            beg = sit.head(-22, 0, 14);
            // As deep as its legs allow.
            float a = java.lang.Math.min(24, (float) java.lang.Math.toDegrees(java.lang.Math.asin((leg - java.lang.Math.min(1.6f, leg * 0.55f)) / (shoulder - hip))));
            bow = new Pose(0, a, 0, -76 - a, -76 - a, -a, -a, -8, 0, 0, 58 - curl, 0, 0, 0);
            hop = new Pose(0.3f, -52, 0, -6, 12, 52, 52, -16, 0, 0, 40, 0, 0, 0);
            dig = new Pose(0.6f, a / 2, 0, -30, -30, -a / 2, -a / 2, 30, 0, 0, 45, 0, 0, 0.8f);
        }
        /** How far the ears go up from the neck, and the nose to the front. */
        float ears() { return switch (this) { case LAB -> 6; case HUSKY -> 9.3f; case DACHS -> 5; case PUP -> 5.2f; case HUSKY_PUP -> 7.5f; case DACHS_PUP -> 4.5f; }; }
        float nose() { return small ? 6.2f : 8.9f; }
        /** The model of a part. */
        String model(int part) { return "dog_" + id + (part == BODY ? "_body" : part == HEAD ? "_head" : part == TAIL ? "_tail" : part < LEGS + 2 ? "_front" : "_back"); }
        /** The kind that a fur belongs to, or null: that dog keeps the body of a wolf. */
        static Kind of(String fur, boolean adult) { return switch (fur) { case "stalin:pets_golden" -> adult ? LAB : PUP; case "stalin:pets_husky" -> adult ? HUSKY : HUSKY_PUP; case "stalin:pets_dachshund" -> adult ? DACHS : DACHS_PUP; default -> null; }; }
    }
}
