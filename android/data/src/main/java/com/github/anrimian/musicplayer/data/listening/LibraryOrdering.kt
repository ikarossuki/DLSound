package com.github.anrimian.musicplayer.data.listening

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator

val naturalOrder: Comparator<String> by lazy {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    if (collator is RuleBasedCollator) collator.numericCollation = true
    collator.freeze()
    Comparator { a, b -> collator.compare(a,b) }
}
