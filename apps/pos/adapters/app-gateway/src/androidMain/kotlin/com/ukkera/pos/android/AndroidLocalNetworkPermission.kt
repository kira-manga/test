package com.ukkera.pos.android

import android.content.Context
import com.ukkera.pos.rpc.AndroidLocalNetworkAccess

/** Platform socket access only; never employee, device or branch authority. */
public object AndroidLocalNetworkPermission {
    public const val NAME: String = AndroidLocalNetworkAccess.PERMISSION

    public fun isGranted(context: Context): Boolean = AndroidLocalNetworkAccess.isGranted(context)

    public fun requireGranted(context: Context): Unit = AndroidLocalNetworkAccess.requireGranted(context)
}
