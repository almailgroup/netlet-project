package com.netlet.marketplace.net

import com.netlet.marketplace.model.MemberChange
import com.netlet.marketplace.model.TeamAdded
import com.netlet.marketplace.model.TeamDetailsChanged
import com.netlet.marketplace.model.TeamDesk
import com.netlet.marketplace.model.TeamRoleMade
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** NetLet's team page (`team.*`), the iPhone's `API.teamDesk` and its neighbours. */
object TeamApi {
    @Serializable data class Member(val userId: Int)
    @Serializable data class RoleId(val id: Int)
    @Serializable data class Role(val name: String, val nameAr: String, val areas: List<String>)
    @Serializable data class RoleUpdate(val id: Int, val name: String, val nameAr: String, val areas: List<String>)
    @Serializable data class TwoStep(val required: Boolean)

    val desk = Procedure.query("team.desk", TeamDesk.serializer())
    val add = Procedure.mutation("team.add", JsonElement.serializer(), TeamAdded.serializer())
    val create = Procedure.mutation("team.create", JsonElement.serializer(), TeamAdded.serializer())
    val setRole = Procedure.mutation("team.setRole", JsonElement.serializer(), JsonElement.serializer())
    val remove = Procedure.mutation("team.remove", Member.serializer(), JsonElement.serializer())
    val roleCreate = Procedure.mutation("team.roles.create", Role.serializer(), TeamRoleMade.serializer())
    val roleUpdate = Procedure.mutation("team.roles.update", RoleUpdate.serializer(), JsonElement.serializer())
    val roleDelete = Procedure.mutation("team.roles.delete", RoleId.serializer(), JsonElement.serializer())
    val setTwoStep = Procedure.mutation("team.setTwoStep", TwoStep.serializer(), JsonElement.serializer())
    val editMember = Procedure.mutation("team.editMember", JsonElement.serializer(), TeamDetailsChanged.serializer())

    private fun role(roleId: Int?): JsonElement = roleId?.let(::JsonPrimitive) ?: JsonNull

    /** Somebody who has an account, by its email or Kuwaiti mobile; a null role makes a full administrator. */
    fun adding(account: String, roleId: Int?): JsonElement = buildJsonObject {
        put("account", JsonPrimitive(account))
        put("roleId", role(roleId))
    }

    /** A new account made here, with the password it signs in with. */
    fun creating(email: String, password: String, name: String?, roleId: Int?): JsonElement = buildJsonObject {
        put("email", JsonPrimitive(email))
        put("password", JsonPrimitive(password))
        put("name", name?.let(::JsonPrimitive) ?: JsonNull)
        put("roleId", role(roleId))
    }

    /**
     * A member's details: only what changed is sent, a name emptied as null,
     * and the administrator's own password or code with a new email or password.
     */
    fun editing(userId: Int, change: MemberChange, confirm: String): JsonElement = buildJsonObject {
        put("userId", JsonPrimitive(userId))
        if (change.nameChanged) put("name", change.name?.let(::JsonPrimitive) ?: JsonNull)
        change.email?.let { put("email", JsonPrimitive(it)) }
        change.password?.let { put("password", JsonPrimitive(it)) }
        if (change.asksConfirm) put("confirm", JsonPrimitive(confirm))
    }

    fun setting(userId: Int, roleId: Int?): JsonElement = buildJsonObject {
        put("userId", JsonPrimitive(userId))
        put("roleId", role(roleId))
    }

}
