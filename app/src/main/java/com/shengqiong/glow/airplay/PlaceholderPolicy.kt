package com.shengqiong.glow.airplay

object PlaceholderPolicy {

    fun isRefusal(status: Int): Boolean = status == 400

    fun shouldOffer(toggleOn: Boolean, refused: Boolean): Boolean =
        toggleOn && !refused
}
