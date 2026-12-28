// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

// Constants of the base-2 float kernel, 12 words, least significant first, the top bit of the
// last word set: decimal128-c's Base2FloatTables.h, from decimal128-c-libbid 648b420
// src/bid_wide_tables.h (make_wide_tables.py), transcribed by a script. No caller writes an element.
final class Base2FloatTables {

    private Base2FloatTables() {
    }

    // ln 2, 768 fraction bits
    static final long[] BASE2_FLOAT_LN2 = {
        0x256fa0ec7657f74bL, 0xb9ea9bc3b136603bL, 0x1acbda11317c387eL, 0x3e96ca16224ae8c5L,
        0x27573b291169b825L, 0xed2eae35c1382144L, 0x559552fb4afa1b10L, 0xe7b876206debac98L,
        0x8a0d175b8baafa2bL, 0x40f343267298b62dL, 0xc9e3b39803f2f6afL, 0xb17217f7d1cf79abL};

    // pi / 4, 768 fraction bits (pi with the exponent 2)
    static final long[] BASE2_FLOAT_PI = {
        0xee386bfb5a899fa6L, 0x0bff5cb6f406b7edL, 0xf44c42e9a637ed6bL, 0xe485b576625e7ec6L,
        0x4fe1356d6d51c245L, 0x302b0a6df25f1437L, 0xef9519b3cd3a431bL, 0x514a08798e3404ddL,
        0x020bbea63b139b22L, 0x29024e088a67cc74L, 0xc4c6628b80dc1cd1L, 0xc90fdaa22168c234L
    };

    static final int BASE2_FLOAT_INV_PI_WORDS = 338;

    static final long[] BASE2_FLOAT_INV_PI = {
        0xb8f15baad4c53e00L, 0xaa99f8531eda1cccL, 0xc93a49a71c05497bL, 0x3c71553b2867f0aaL,
        0x7e4fd2fb951c4e34L, 0x1361183878020a09L, 0x42cb4bb595648fc5L, 0x8f0de886da69c34fL,
        0x405005b95188ae2fL, 0x5325ee01615f09dfL, 0xcac711a49bcc1afaL, 0xb0f11bf8d1104f7fL,
        0xe31a1ab3136ada18L, 0x748ec903e8a25751L, 0x6860e4b02b8c975bL, 0x26a87e1afad76ad1L,
        0xe518c10a5ab6f4ffL, 0x6dcf3b7adcd78ae7L, 0x64098a42fce95fddL, 0xaf9a29f15ad564d7L,
        0xeb21a7ec8e6fa2a1L, 0x282debe40670ca35L, 0x37ec8b18d8dfe5daL, 0x67f3f83a01ea6b02L,
        0x317d3d8b7a6cd315L, 0x58994b2e7fa81b31L, 0xd62cae2aef10961cL, 0x9297a5e3dc52c8bfL,
        0xba0ad0eab591b7fbL, 0x98028d7810d04fe5L, 0x73c9e7eab54796b9L, 0x4372b546e1a1b118L,
        0xe2b60198db9dc5fcL, 0x0f6a82f4cc23a1cfL, 0xf56458e564b59bf9L, 0xb51cfc7518cf1c0eL,
        0x0526ef7f2b880841L, 0x533b424ab28f55cfL, 0x77061097f9aeb6c4L, 0xb02b56d5eb17b24bL,
        0xb88e8a2434c8a406L, 0x135e22aaf3ac2e5aL, 0x9a392333bd0d09cfL, 0x0586d2e73fac560cL,
        0xf404d7c8a486b9efL, 0xf35906aadda89bbcL, 0xfb0cec41c60e330cL, 0xfcd9b892d39116fdL,
        0x706017077e20505dL, 0xecb76173ebaab182L, 0x2428ae9697a74aaaL, 0x2bf100cb78f41cdfL,
        0x5e2f2e6753844a6eL, 0x20d377518c3bad13L, 0xb9edb0da7f119f36L, 0x97d4d82879eefcfaL,
        0x995d7c243396468dL, 0xea2cbdc6152241f9L, 0x75b20ee85dd1f2acL, 0x3945dee770b070a1L,
        0x48cc167d988d8d04L, 0x5564973274432b98L, 0x789a9de3520d2568L, 0x92a4b6d97132592fL,
        0xc84a6fc988e85a15L, 0x23e06a968f8cd6e9L, 0xdf85e11a913a3f51L, 0xfc31739df9479cdaL,
        0x9d4ea009e8660df2L, 0x470b19da9dd8c40eL, 0x1c9ec75291d51983L, 0xd4a7ec5700f330daL,
        0x128f3f9f6c4ba75dL, 0xa3fbd4ca61d569c9L, 0xbf4518dd9b2c4adbL, 0x30296e9a7c2b1d75L,
        0xa39385d5e1d39a5dL, 0x53a59c7e2675595dL, 0xc4d94af9b25478d7L, 0x26ac80c038f0709fL,
        0x9a003b80692afa7eL, 0x412e1935ad93a376L, 0xb6f6b93d469cd4dcL, 0x1b0b4f9d6250d141L,
        0xdaeb6fc130eecb01L, 0xa6bf37a88cd2d5fcL, 0xab0a047890954edaL, 0x3f195c87c77ad3f3L,
        0x654c2731c13811beL, 0x67345a7684904fa2L, 0xb48cca4d4a94d414L, 0xee28d231ee93eef0L,
        0xd1b2d8c99e85be5eL, 0x134533fbdfc90695L, 0x3dedf2e11d62757aL, 0x1344449e3c726254L,
        0x150d1640095fa1c8L, 0xca3c9643b0883da6L, 0x62a3b121c29dc310L, 0xe9e7e287d72d6dc3L,
        0x452ce295fd4a62e0L, 0x7da4f4ab7fe5078eL, 0x9cf371c4ea4f72a0L, 0x84372cc31510c1a3L,
        0x7b2a91c415aadd20L, 0x2f5233bdbd565d51L, 0xa175b3efceff2feaL, 0x4fa02aa3ee1d3a70L,
        0x10a5413d90e7cc6eL, 0xcba6441b68fcd9c9L, 0x02b4f85932d3c43fL, 0xa8d899cc876bd4a4L,
        0x9c13414df3e55206L, 0x569c6e49b3d5742aL, 0x2b573cf29b114491L, 0xe02a4f7d4327fe03L,
        0x1610ebf9accc3d6cL, 0xeeee8e16d08c57a3L, 0xe341a8881f6c2438L, 0x0be4cdac30de2bf0L,
        0x6ecdc733f799c95cL, 0x775e1a662ef4302fL, 0xdafa7ae5fe16de1aL, 0x1377291f8788bf88L,
        0xdc380d324ab4b02dL, 0x2a956b63604b0c85L, 0x29c64ca766112a6eL, 0xb5257dec0e17c25aL,
        0x109c646c8d857e40L, 0x77e49a97309c97a2L, 0x426a74d4da7e68f7L, 0xfa70b69dc7164371L,
        0x1f662f88a505fefdL, 0xdc906b552f35ce15L, 0x2bb7c4ab1671e74cL, 0x5a07666796c4891aL,
        0x9b62ca2b546c5ad4L, 0x4be213d418e1b778L, 0x6c89ecf65cdd45feL, 0xdf7efef7a2ab1b3fL,
        0x333f0b1480bb3d4fL, 0x3a160a86860c40caL, 0x125d3a303ef2c56cL, 0x64daa8805b86d971L,
        0xe354e7fbefb994ddL, 0xceb766bdb91f3508L, 0x8449ba2ebe5956b5L, 0xfff13537637ed860L,
        0x1ac8b7e2f00446ebL, 0xfe94f9eb73e53e11L, 0x07211f0e43e230f4L, 0x6349372e975676a2L,
        0x0c232fbaaafadee9L, 0xb489ed781e1d5d23L, 0xe1cbd26a2c3be2f1L, 0x323e6c324d98df6cL,
        0xa764656b20f9f46fL, 0x3dee036622f07d14L, 0xb94a9d83519aa060L, 0x59242aa8877d8f61L,
        0xb58380d658466860L, 0x6f64fab05f88b2a6L, 0x40009066436eb8dbL, 0x2fabd2589f8a4a9cL,
        0xe3fa46a686d31d10L, 0x27de7c16cc2d6bcaL, 0xa7b5345415252d62L, 0x44bdff7982cf5fdcL,
        0x43957eed5b12b59aL, 0xb2058a46a0cb6f5fL, 0x8013f80a3fc303f0L, 0x652e35040baa972aL,
        0xe0edcdde8bd5c0d1L, 0x7cda65ed08e85f3eL, 0x9069d159852e97a1L, 0x16a046d066a7ccd2L,
        0x34c7bbff93c00186L, 0x846a58f510fb8b72L, 0xe1d90e9b1950d25bL, 0xb709f2182ed49742L,
        0xa85bea8f627899afL, 0x702b3580a94c9baaL, 0x0931422e5ca4b0b8L, 0x02d06ead23b790e9L,
        0x7eb65fd100527236L, 0xb092e73864dc6598L, 0xc20b6f982196e39aL, 0x9cb3caaddf98a46bL,
        0x5ea6d7f3d9b736c7L, 0x1419b3b0c30c1575L, 0x0ab742ffc3fe839fL, 0x3b727e548338401fL,
        0xfd7f6dc4fedf44b6L, 0x95090b16dbee7ef2L, 0x83ed07553b50acbdL, 0xdb5a1694bf4025d3L,
        0xcd578049a9d6822bL, 0xe3c85b6d951d12d1L, 0x6ede2e1fb6ef680fL, 0xfa406317f8564d76L,
        0xd6e1ed2443502efbL, 0x6896f8d8e0ccc63bL, 0x5d335567e7bb0e81L, 0x75f7ac254ddbed62L,
        0xc4a9d36371373780L, 0xbb7c918245bdb90bL, 0xe0e9079f85e6bc2dL, 0x998d55785432a7d2L,
        0x74a127525f09da91L, 0x599ec78dab84e69bL, 0x8203117d0ef26cd2L, 0x184055fb46330ae5L,
        0xfcb579df3aefc994L, 0x94dfab2b9d7fa3dcL, 0x3326b25b82f69832L, 0x8aefd0d7006d7d86L,
        0xb41bedfe55d0d718L, 0xef318cf7c63b2945L, 0x54f34a4955b4216eL, 0xe352e527669bd39bL,
        0x2de1ec62497aa5d6L, 0x98b683da1c8a9006L, 0x81fb7804c62015ccL, 0xce3d16cbab60419fL,
        0x76d789132e26e136L, 0x07551d28e1518ed7L, 0xbb41b2199d848d4aL, 0x916dd50a05179344L,
        0x6913baa4fb5b75ddL, 0xdcc4e3dea0080279L, 0x0c2c8ad2b15de5b0L, 0x3625ffed87c81c3bL,
        0x4908886c7407d7c0L, 0x9b8ad0402e49c02dL, 0x6ef3db8b9def8415L, 0xef2098ce9cc94638L,
        0x9fd1feca21c64306L, 0x331ef03241eecbcbL, 0x93fe005438f524e1L, 0x52024a03bbb81879L,
        0x4844ecc42839165fL, 0x5666632a0a56b571L, 0xb5a4dd138e94b4cbL, 0xda62bb750bfcc3beL,
        0x4e8393a8022eed9dL, 0x8485b4fa956ab30aL, 0x2dea38a7372a22e0L, 0x886c369924193aa6L,
        0xc4c294a92ae0321bL, 0xd92f9f6e81aea03fL, 0x99cc103f25fab431L, 0x48da28a9e8f90567L,
        0x37778b4fd34a477bL, 0x126b5ed33efbb924L, 0x77164855238173baL, 0x98008606b40425acL,
        0x1298c69cba7b8e02L, 0x2ec6dc0acf84f2deL, 0x24365233a1393899L, 0x1b2faf877eddda4dL,
        0x73714b98ccb5f6c4L, 0xa0c4effa4bca7442L, 0xcb6598a50b3cf13cL, 0xaa864853b90ff3b5L,
        0x9761492397993db6L, 0xce09443d9055cfdaL, 0x38e0d9849779a285L, 0xd9947c63ca02c99fL,
        0x7a9f09c078f661f3L, 0x5f00664a0f776738L, 0xea72a494886afefeL, 0x48d926f98b8056a1L,
        0xa309622ce22262e4L, 0xe13be4890a13024dL, 0x9b6ce569541446b0L, 0xc0c6b3e09322e52aL,
        0xb7b1d316e5dffa77L, 0xbc39c52d4657deebL, 0xbbae41e151c41e30L, 0x055a4ce9f953033fL,
        0x212fd76730b55214L, 0xa52469b3886c6ed5L, 0x7abfd856f9748f21L, 0x31094180a441adc7L,
        0x8ef9adf00c1a0997L, 0x8465bef028600bd3L, 0x26ac711965630b71L, 0x4def141169744314L,
        0xaeebef0b6f1dac49L, 0x66e277849b366a1fL, 0xb29144f419305ff3L, 0xcca3fdd66c3fbf5bL,
        0xff98cfb50f3330abL, 0x8f800d8578efe70cL, 0x923bc56b11aa2d5cL, 0x6ceb1d9c4253e591L,
        0xd83d738a8bab24e0L, 0xb255ebb87c3e31abL, 0x8c0851fe3b26954eL, 0xd3da6aaa9bfb1f6bL,
        0x4d803119be695a4bL, 0x233ec316b8f1cd63L, 0x6256a0a6962e8006L, 0x8ae30a5ace8ce1e1L,
        0x7d376abb9698219dL, 0xc3f890c83e3e1235L, 0x4f9d0f9ae5793f8eL, 0xe19e9377b58f2f7cL,
        0x19616f27cc193eddL, 0x52ff83829fbf19f4L, 0x6ed7a268ab8c829fL, 0x41ace23b45cb0e53L,
        0x0ce1b3e6ee740495L, 0xb0713de04635a3e2L, 0x83030aab6539d464L, 0x46ffec4026b99398L,
        0x32ccc2af8a503420L, 0xd4f1c8b0af730d84L, 0xf867de104d7a1b0eL, 0x2b0198237e3db5d5L,
        0x35fdafd88fc6ae84L, 0x9e839cfbc5294975L, 0xba93dd63f5f2f8bdL, 0xa7a31fb34f2ff516L,
        0xb69b3f6793e584dbL, 0xf79788c5ad05368fL, 0x8ffc4bffef02cc07L, 0x4e422fc5defc941dL,
        0x9cc8eb1cc1a99cfaL, 0x74ce38135a2fbf20L, 0x74411afa975da242L, 0x7f0ef58e5894d39fL,
        0x0324977504e8c90eL, 0xdb92371d2126e970L, 0xff28b1d5ef5de2b0L, 0x6db14acc9e21c820L,
        0xfe13abe8fa9a6ee0L, 0x517cc1b727220a94L
    };
}
