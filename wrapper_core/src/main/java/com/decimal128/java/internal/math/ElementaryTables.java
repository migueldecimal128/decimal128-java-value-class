// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

// The constants of the elementary functions, least significant word first, generated
// from decimal128-c 670cf10 by a script: core/include/FixedPointTables.h (which
// decimal128-c-libbid 7180e91's make_fixed_tables.py wrote), and the tables of
// core/src/MultiPrecisionElementary.c with PowerOfTenReciprocals192.inc. Do not edit by
// hand. The 16-bit tables are ints here. No caller writes an element.
final class ElementaryTables {

    private ElementaryTables() {
    }

    // ln 10 - 2 and ln 2, 256 fraction bits
    static final long[] FIXED_LN10 = {0x0f187a0807c0b5caL, 0x8a3fb3e76977e43aL, 0xa95b58ae0b4c28a3L, 0x4d763776aaa2b05bL};

    static final long[] FIXED_LN2 = {0x8a0d175b8baafa2cL, 0x40f343267298b62dL, 0xc9e3b39803f2f6afL, 0xb17217f7d1cf79abL};

    static final long[] FIXED_INVLN2_511 = {0xc4bfaf0353df39b3L, 0xea90b9e60c4a909fL, 0x24d92f75c16be0b3L, 0xde1c43f755176cd6L, 0x8b25166cd1a13247L, 0xeb577aa8dd695a58L, 0xbe87fed0691d3e88L, 0xb8aa3b295c17f0bbL};

    static final long[] FIXED_INVLN10_512 = {0x37d15c696466d3daL, 0x8c671decfe9c6e5eL, 0x4911aac96323250aL, 0x3aa1277d0a0179f9L, 0x1d1f96a27bc7529eL, 0x1f71a30122e4d101L, 0x9aadd557d699ee19L, 0x6f2dec549b9438caL};

    // 10^-(16 j) is the row / 2^the shift, rounded down
    static final long[][] FIXED_P10 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L, 0x8000000000000000L},
        {0x23ccd3484db670aaL, 0xbf716c1add27f085L, 0x4c2ebe687989a9b3L, 0xe69594bec44de15bL},
        {0x59e338e387ad8e28L, 0x0b5b1aa028ccd99eL, 0x67de18eda5814af2L, 0xcfb11ead453994baL},
        {0x2d7c5b2adc630227L, 0x3a63263a538df733L, 0x5560c018580d5d52L, 0xbb127c53b17ec159L},
        {0x0e128b5d938cfb3fL, 0x2a1fee40d90aab31L, 0x3f2398d747b36224L, 0xa87fea27a539e9a5L},
        {0x3ad57881e73ed978L, 0x021da8c6f15375a1L, 0xdccd879fc967d41aL, 0x97c560ba6b0919a5L},
    };

    // the shifts
    static final int[] FIXED_P10_SHIFT = {255, 309, 362, 415, 468, 521};

    // e^(i/4), 188 fraction bits
    static final long[][] EXP_T1 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x1000000000000000L},
        {0xec43887164bbe2b1L, 0x67bc3b69baabe534L, 0x148b5e3c3e818667L},
        {0x1f651f16c130b476L, 0x72dfefab6df33f9bL, 0x1a61298e1e069bc9L},
        {0x56208d5aaa84203cL, 0x986addc7dcee21f2L, 0x21df3b68cfb9ef7aL},
        {0x762e7160f38b4da5L, 0xabf7158809cf4f3cL, 0x2b7e151628aed2a6L},
        {0xe2b1b9c96cec0a54L, 0xea9e08a299ccb1e2L, 0x37d871db61f5dfcaL},
        {0x063c9d08d6a2b332L, 0x6e4658d43e9de43dL, 0x47b4ff993f15055fL},
        {0x1715276012d709b2L, 0xe8026f762a8662e9L, 0x5c12da416eb2fab7L},
        {0x11eb9ebd93c887ebL, 0xce8ee881ada2aeeaL, 0x763992e35376b730L},
        {0x7ff6f0614a7c1cffL, 0x5732b338b50f59f2L, 0x97cdc417a3f405a6L},
    };

    // e^(i/32) - 1, 192 fraction bits
    static final long[][] EXP_T2 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0xaa5017852446806bL, 0x0bd083aba80c97a6L, 0x08205601127ec98eL},
        {0xba29557587c246f9L, 0xb1a019e225c9a951L, 0x1082b577d34ed7d5L},
        {0xe7b47b51d4d864e8L, 0x3d18cdba80eabc29L, 0x192937074e0cd689L},
        {0x78bf0c84a957057dL, 0xed688384e06b8d42L, 0x2216045b6f5ccf9cL},
        {0x6542ec4461ea8a1eL, 0x3767c0c59d7d934aL, 0x2b4b58b372c79501L},
        {0x08e6b0a713048f18L, 0xe0c48cb7c6649345L, 0x34cb8170b58352d4L},
        {0x577607602144b394L, 0x77bdc040c05156d7L, 0x3e98deaa11dcbaa3L},
    };

    // e^(i/256) - 1, 192 fraction bits
    static final long[][] EXP_T3 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0xbcf00c930cec0edeL, 0x8a2a42d26aa9ee67L, 0x0100802ab55777d2L},
        {0x6f63923ddae1f48dL, 0x326382bc73689d32L, 0x0202015600445b0cL},
        {0x65b11db81591418bL, 0xd9411a1cee76ca2dL, 0x0304848362076a08L},
        {0x6f21041f46276ecbL, 0xb864b3e9044e6b45L, 0x04080ab55de3917aL},
        {0x4ef6a65a3035e9a8L, 0xda1f7b86de3f8e86L, 0x050c94ef7a206dc2L},
        {0x857a4e668c209c14L, 0x5659d75e95b76e1aL, 0x06122436410dd14eL},
        {0x7ec98c18610614cdL, 0xdb328b919e690984L, 0x0718b98f42084efbL},
    };

    // 1/n!, 192 fraction bits
    static final long[][] FIXED_FACT = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0x0000000000000000L, 0x0000000000000000L, 0x8000000000000000L},
        {0xaaaaaaaaaaaaaaabL, 0xaaaaaaaaaaaaaaaaL, 0x2aaaaaaaaaaaaaaaL},
        {0xaaaaaaaaaaaaaaabL, 0xaaaaaaaaaaaaaaaaL, 0x0aaaaaaaaaaaaaaaL},
        {0x2222222222222222L, 0x2222222222222222L, 0x0222222222222222L},
        {0x5b05b05b05b05b06L, 0x05b05b05b05b05b0L, 0x005b05b05b05b05bL},
        {0x0d00d00d00d00d01L, 0x00d00d00d00d00d0L, 0x000d00d00d00d00dL},
        {0x01a01a01a01a01a0L, 0xa01a01a01a01a01aL, 0x0001a01a01a01a01L},
        {0xe3bc74aad8e671f5L, 0x671f5583911ca002L, 0x00002e3bc74aad8eL},
        {0xe392d8777c170b65L, 0xd71cbbc05b4fa999L, 0x0000049f93edde27L},
        {0x71c7880adcbc46dbL, 0x138e3f9d1f92e0dfL, 0x0000006b99159fd5L},
        {0xf425f600e7ba5b3dL, 0x6c4bdaa26d4c3d67L, 0x00000008f76c77fcL},
        {0xd7b4269d9babdfa2L, 0x43684be51c198e91L, 0x00000000b092309dL},
        {0xfd1f2754668c46d5L, 0x603e4e905d6f8a2eL, 0x000000000c9cba54L},
        {0x774657f48f5eaf64L, 0x399dc0f88ec32b58L, 0x0000000000d73f9fL},
        {0x8774657f48f5eaf6L, 0xf399dc0f88ec32b5L, 0x00000000000d73f9L},
        {0xcbbb8d7ff53ba469L, 0x3b81856a53593028L, 0x000000000000ca96L},
        {0x4435161554bc33cdL, 0x3c31dcbecbbdd802L, 0x0000000000000b41L},
        {0xf61dbdcb3a5abf5cL, 0xa4da340a0ab92650L, 0x0000000000000097L},
        {0x72b4afe3c2eaeff8L, 0x950ae900808941eaL, 0x0000000000000007L},
    };

    // 1/n, 192 fraction bits
    static final long[][] FIXED_INV = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0x0000000000000000L, 0x0000000000000000L, 0x8000000000000000L},
        {0x5555555555555555L, 0x5555555555555555L, 0x5555555555555555L},
        {0x0000000000000000L, 0x0000000000000000L, 0x4000000000000000L},
        {0x3333333333333333L, 0x3333333333333333L, 0x3333333333333333L},
        {0xaaaaaaaaaaaaaaabL, 0xaaaaaaaaaaaaaaaaL, 0x2aaaaaaaaaaaaaaaL},
        {0x9249249249249249L, 0x4924924924924924L, 0x2492492492492492L},
        {0x0000000000000000L, 0x0000000000000000L, 0x2000000000000000L},
        {0x71c71c71c71c71c7L, 0xc71c71c71c71c71cL, 0x1c71c71c71c71c71L},
        {0x999999999999999aL, 0x9999999999999999L, 0x1999999999999999L},
        {0x45d1745d1745d174L, 0x745d1745d1745d17L, 0x1745d1745d1745d1L},
        {0x5555555555555555L, 0x5555555555555555L, 0x1555555555555555L},
        {0xb13b13b13b13b13bL, 0x3b13b13b13b13b13L, 0x13b13b13b13b13b1L},
        {0x4924924924924925L, 0x2492492492492492L, 0x1249249249249249L},
        {0x1111111111111111L, 0x1111111111111111L, 0x1111111111111111L},
        {0x0000000000000000L, 0x0000000000000000L, 0x1000000000000000L},
        {0x0f0f0f0f0f0f0f0fL, 0x0f0f0f0f0f0f0f0fL, 0x0f0f0f0f0f0f0f0fL},
        {0x38e38e38e38e38e4L, 0xe38e38e38e38e38eL, 0x0e38e38e38e38e38L},
        {0x35e50d79435e50d8L, 0xe50d79435e50d794L, 0x0d79435e50d79435L},
        {0xcccccccccccccccdL, 0xccccccccccccccccL, 0x0cccccccccccccccL},
        {0x30c30c30c30c30c3L, 0xc30c30c30c30c30cL, 0x0c30c30c30c30c30L},
        {0xa2e8ba2e8ba2e8baL, 0xba2e8ba2e8ba2e8bL, 0x0ba2e8ba2e8ba2e8L},
        {0x90b21642c8590b21L, 0x42c8590b21642c85L, 0x0b21642c8590b216L},
        {0xaaaaaaaaaaaaaaabL, 0xaaaaaaaaaaaaaaaaL, 0x0aaaaaaaaaaaaaaaL},
        {0x3d70a3d70a3d70a4L, 0xa3d70a3d70a3d70aL, 0x0a3d70a3d70a3d70L},
    };

    // a / 2^6, just above 1 / (1 + i/2^3)
    static final int[] LOG_A1 = {64, 57, 52, 47, 43, 40, 37, 35};

    // -ln(a / 2^6), 192 fraction bits
    static final long[][] LOG_T1 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0xee75d01d2f5cf839L, 0x07e9c5ccc062faabL, 0x1da727638446a250L},
        {0xdc622be3d3d16e7cL, 0x57d4ef4b901b99b9L, 0x3527da7915b3c6deL},
        {0x7ac0c1726d83130eL, 0x2d81af57139d42afL, 0x4f0949dcccc60ed5L},
        {0xc945d3744ba7641aL, 0x16bf4983e3860333L, 0x65ce8d0c4d5ab73bL},
        {0x798d58b260eaf47cL, 0x7e3375b2047fb219L, 0x785228689c9b3653L},
        {0x452a3c16f46eba80L, 0xbe2ad19415fe25a5L, 0x8c47720791e53313L},
        {0xf03153c16a18d70aL, 0xe549f9aaea3cb5e0L, 0x9a81456cec642e0fL},
    };

    // a / 2^9, just above 1 / (1 + i/2^6)
    static final int[] LOG_A2 = {512, 505, 497, 490, 482, 475, 469, 462, 456, 449, 443};

    // -ln(a / 2^9), 192 fraction bits
    static final long[][] LOG_T2 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0xc4ad62c28a05707dL, 0x03104602610fe08eL, 0x03862e7098ebe0ccL},
        {0xd73c18e035951270L, 0x5b44595cab183c2cL, 0x079cafca04f39457L},
        {0x25e20baa00ae036aL, 0x827cca0bcc06c2f9L, 0x0b3e4a796a5dac20L},
        {0x897e8027f5b25513L, 0x3606d89093278a93L, 0x0f7518e0035c3dd8L},
        {0xdccafae851494c99L, 0x4abf23bdc2c4f786L, 0x1333d7f8183f4b6aL},
        {0xdaacf95c609055ddL, 0x4c9d3301c090ed8aL, 0x1674f089365a7999L},
        {0xc7a919c22b3a87bcL, 0x28d77f06f69a6418L, 0x1a4e7640b1bc37a9L},
        {0xee75d01d2f5cf839L, 0x07e9c5ccc062faabL, 0x1da727638446a250L},
        {0x28ddbdcb82b20278L, 0x6affd511b534b72aL, 0x219cfd9b9985194bL},
        {0xf698d9c23c6ad0f7L, 0x359302e667771d5aL, 0x250ea7782357494eL},
    };

    // a / 2^12, just above 1 / (1 + i/2^9)
    static final int[] LOG_A3 = {4096, 4089, 4081, 4073, 4065, 4057, 4049, 4041, 4033, 4026, 4018};

    // -ln(a / 2^12), 192 fraction bits
    static final long[][] LOG_T3 = {
        {0x0000000000000000L, 0x0000000000000000L, 0x0000000000000000L},
        {0x3322f1b219ba36e8L, 0x70aa7986df79c540L, 0x0070188727ae67b8L},
        {0xf93e8d293b96a6e0L, 0x1fc26cccb7e4b5b0L, 0x00f070c68195713fL},
        {0x2abc9c83836bd0bdL, 0xf5b5cfc687f50b28L, 0x0171097e8d2eab3fL},
        {0x987e8c12e6b62206L, 0xb21b02c904939d9cL, 0x01f1e2f030b45d7fL},
        {0xec10ca71f2661f23L, 0xeff59b4e44065b64L, 0x0272fd5cb490f8c2L},
        {0x5351020351ad996dL, 0x71b546754badea96L, 0x02f45905c4258c91L},
        {0x6f8f018b6abb0920L, 0x8077d52fb696a1ccL, 0x0375f62d6e923361L},
        {0xe14342867623d948L, 0x9ec5f9384d383363L, 0x03f7d51627807b24L},
        {0x2286d000e55d7417L, 0x4daa716eb31a2592L, 0x0469ae46b1cce187L},
        {0xacefb1c8602f43a1L, 0x23a02f82a1d4737cL, 0x04ec092de3159a5eL},
    };

    // ln 2 to nine words: the integer of these words times 2^-576 (MultiPrecisionElementary.c LN2_WORDS)
    static final long[] MULTI_PRECISION_LN2_WORDS = {0x3e96ca16224ae8c5L, 0x27573b291169b825L, 0xed2eae35c1382144L, 0x559552fb4afa1b10L, 0xe7b876206debac98L, 0x8a0d175b8baafa2bL, 0x40f343267298b62dL, 0xc9e3b39803f2f6afL, 0xb17217f7d1cf79abL};

    // ln 10 to nine words: the integer of these words times 2^-574 (MultiPrecisionElementary.c LN10_WORDS)
    static final long[] MULTI_PRECISION_LN10_WORDS = {0x782cf8a28a8c911eL, 0xfb8f788402e516d6L, 0x2c622418410be2daL, 0xcc70cbc02c5f0d68L, 0x962f02d7b1a8105cL, 0x83c61e8201f02d72L, 0xe28fecf9da5df90eL, 0xea56d62b82d30a28L, 0x935d8dddaaa8ac16L};

    // POWER_OF_TEN_RECIPROCALS[k-1] is the first 192 bits of 10^-k, least significant word
    // first: the integer part of 2^(t+191) / 10^k, where 10^k has t bits
    // (MultiPrecisionElementary.c, PowerOfTenReciprocals192.inc).
    static final long[][] POWER_OF_TEN_RECIPROCALS = {
        {0xccccccccccccccccL, 0xccccccccccccccccL, 0xccccccccccccccccL},
        {0xd70a3d70a3d70a3dL, 0x3d70a3d70a3d70a3L, 0xa3d70a3d70a3d70aL},
        {0x78d4fdf3b645a1caL, 0x645a1cac083126e9L, 0x83126e978d4fdf3bL},
        {0xc154c985f06f6944L, 0xd3c36113404ea4a8L, 0xd1b71758e219652bL},
        {0xcddd6e04c0592103L, 0x0fcf80dc33721d53L, 0xa7c5ac471b478423L},
        {0xd7e45803cd141a69L, 0xa63f9a49c2c1b10fL, 0x8637bd05af6c69b5L},
        {0x8ca08cd2e1b9c3dbL, 0x3d32907604691b4cL, 0xd6bf94d5e57a42bcL},
        {0x3d4d3d758161697cL, 0xfdc20d2b36ba7c3dL, 0xabcc77118461cefcL},
        {0xfdd7645e011abac9L, 0x31680a88f8953030L, 0x89705f4136b4a597L},
        {0x2fbf06fcce912adcL, 0xb573440e5a884d1bL, 0xdbe6fecebdedd5beL},
        {0xf2ff38ca3eda88b0L, 0xf78f69a51539d748L, 0xafebff0bcb24aafeL},
        {0xf598fa3b657ba08dL, 0xf93f87b7442e45d3L, 0x8cbccc096f5088cbL},
        {0x88f4c3923bf900e2L, 0x2865a5f206b06fb9L, 0xe12e13424bb40e13L},
        {0x6d909c74fcc733e8L, 0x538484c19ef38c94L, 0xb424dc35095cd80fL},
        {0x57a6e390ca38f653L, 0x0f9d37014bf60a10L, 0x901d7cf73ab0acd9L},
        {0xbf716c1add27f085L, 0x4c2ebe687989a9b3L, 0xe69594bec44de15bL},
        {0xff8df0157db98d37L, 0x09befeb9fad487c2L, 0xb877aa3236a4b449L},
        {0x32d7f344649470f9L, 0x3aff322e62439fcfL, 0x9392ee8e921d5d07L},
        {0x1e2652070753e7f4L, 0x2b31e9e3d06c32e5L, 0xec1e4a7db69561a5L},
        {0x181ea8059f76532aL, 0x88f4bb1ca6bcf584L, 0xbce5086492111aeaL},
        {0x467eecd14c5ea8eeL, 0xd3f6fc16ebca5e03L, 0x971da05074da7beeL},
        {0x70cb148213caa7e4L, 0x5324c68b12dd6338L, 0xf1c90080baf72cb1L},
        {0x8d6f439b43088650L, 0x75b7053c0f178293L, 0xc16d9a0095928a27L},
        {0xd78c3615cf3a050cL, 0xc4926a9672793542L, 0x9abe14cd44753b52L},
        {0x8c1389bc7ec33b47L, 0x3a83ddbd83f52204L, 0xf79687aed3eec551L},
        {0x3cdc6e306568fc39L, 0x95364afe032a819dL, 0xc612062576589ddaL},
        {0xca49f1c05120c9c7L, 0x775ea264cf55347dL, 0x9e74d1b791e07e48L},
        {0x76dcb60081ce0fa5L, 0x8bca9d6e188853fcL, 0xfd87b5f28300ca0dL},
        {0x5f16f80067d80c84L, 0x096ee45813a04330L, 0xcad2f7f5359a3b3eL},
        {0x18df2ccd1fe00a03L, 0xa1258379a94d028dL, 0xa2425ff75e14fc31L},
        {0x4718f0a419800802L, 0x80eacf948770ced7L, 0x81ceb32c4b43fcf4L},
        {0x0b5b1aa028ccd99eL, 0x67de18eda5814af2L, 0xcfb11ead453994baL},
        {0x6f7c154ced70ae18L, 0xecb1ad8aeacdd58eL, 0xa6274bbdd0fadd61L},
        {0xbf967770bdf3be79L, 0xbd5af13bef0b113eL, 0x84ec3c97da624ab4L},
        {0x65bd8be79652ca5cL, 0x955e4ec64b44e864L, 0xd4ad2dbfc3d07787L},
        {0xeafe098611dbd516L, 0xdde50bd1d5d0b9e9L, 0xaa242499697392d2L},
        {0xbbfe6e04db164412L, 0x7e50d64177da2e54L, 0x881cea14545c7575L},
        {0x2cca49a15e8a0683L, 0x96e7bd358c904a21L, 0xd9c7dced53c72255L},
    };
}
