// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

// ASCII byte constants used by the parse, print and codec text paths. The names
// (ascii_*) are the same in every port, so the case-sensitive A/a distinction
// survives. Powers of ten are not here: every power is read through the
// pow10_128_dw0/pow10_128_dw1 dword surface of the Primitive tables.
//
//     0 1 2 3 4 5 6 7 8 9 A B C D E F
// 2  SP ! " # $ % & ' ( ) * + , - . /
// 3   0 1 2 3 4 5 6 7 8 9 : ; < = > ?
// 4   @ A B C D E F G H I J K L M N O
// 5   P Q R S T U V W X Y Z [ \ ] ^ _
// 6   ` a b c d e f g h i j k l m n o
// 7   p q r s t u v w x y z { | } ~ DEL
//
// In Java: Swift stores these as UInt8; here they are int (the parse cores read bytes
// into ints), values unchanged.
public final class D128Constants {

    private D128Constants() {
    }

    public static final int ascii_minus = 0x2D;
    public static final int ascii_plus = 0x2B;
    public static final int ascii_dot = 0x2E;
    public static final int ascii_underbar = 0x5F;
    public static final int ascii_lParen = 0x28;
    public static final int ascii_rParen = 0x29;
    public static final int ascii_lSquare = 0x5B;
    public static final int ascii_rSquare = 0x5D;
    public static final int ascii_lCurly = 0x7B;
    public static final int ascii_rCurly = 0x7D;
    public static final int ascii_lAngle = 0x3C;
    public static final int ascii_rAngle = 0x3E;

    public static final int ascii_0 = 0x30;
    public static final int ascii_1 = 0x31;
    public static final int ascii_2 = 0x32;
    public static final int ascii_3 = 0x33;
    public static final int ascii_4 = 0x34;
    public static final int ascii_5 = 0x35;
    public static final int ascii_6 = 0x36;
    public static final int ascii_7 = 0x37;
    public static final int ascii_8 = 0x38;
    public static final int ascii_9 = 0x39;

    public static final int ascii_A = 0x41;
    public static final int ascii_B = 0x42;
    public static final int ascii_C = 0x43;
    public static final int ascii_D = 0x44;
    public static final int ascii_E = 0x45;
    public static final int ascii_F = 0x46;
    public static final int ascii_G = 0x47;
    public static final int ascii_H = 0x48;
    public static final int ascii_I = 0x49;
    public static final int ascii_J = 0x4A;
    public static final int ascii_K = 0x4B;
    public static final int ascii_L = 0x4C;
    public static final int ascii_M = 0x4D;
    public static final int ascii_N = 0x4E;
    public static final int ascii_O = 0x4F;
    public static final int ascii_P = 0x50;
    public static final int ascii_Q = 0x51;
    public static final int ascii_R = 0x52;
    public static final int ascii_S = 0x53;
    public static final int ascii_T = 0x54;
    public static final int ascii_U = 0x55;
    public static final int ascii_V = 0x56;
    public static final int ascii_W = 0x57;
    public static final int ascii_X = 0x58;
    public static final int ascii_Y = 0x59;
    public static final int ascii_Z = 0x5A;

    public static final int ascii_a = 0x61;
    public static final int ascii_b = 0x62;
    public static final int ascii_c = 0x63;
    public static final int ascii_d = 0x64;
    public static final int ascii_e = 0x65;
    public static final int ascii_f = 0x66;
    public static final int ascii_g = 0x67;
    public static final int ascii_h = 0x68;
    public static final int ascii_i = 0x69;
    public static final int ascii_j = 0x6A;
    public static final int ascii_k = 0x6B;
    public static final int ascii_l = 0x6C;
    public static final int ascii_m = 0x6D;
    public static final int ascii_n = 0x6E;
    public static final int ascii_o = 0x6F;
    public static final int ascii_p = 0x70;
    public static final int ascii_q = 0x71;
    public static final int ascii_r = 0x72;
    public static final int ascii_s = 0x73;
    public static final int ascii_t = 0x74;
    public static final int ascii_u = 0x75;
    public static final int ascii_v = 0x76;
    public static final int ascii_w = 0x77;
    public static final int ascii_x = 0x78;
    public static final int ascii_y = 0x79;
    public static final int ascii_z = 0x7A;
}
