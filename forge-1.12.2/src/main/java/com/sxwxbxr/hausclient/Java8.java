package com.sxwxbxr.hausclient;

/**
 * core uses java.util.random.RandomGenerator. The Java 8 stand-in for it looks at these three, which the downgrader
 * leaves out of the jar unless somebody names them; without them the first arrow ends AutoFight with an error.
 */
final class Java8 {
    static final Class<?>[] KEEP = {java.util.random.RandomGenerator.JumpableGenerator.class,
            java.util.random.RandomGenerator.LeapableGenerator.class, java.util.random.RandomGenerator.ArbitrarilyJumpableGenerator.class};

    private Java8() {}
}
