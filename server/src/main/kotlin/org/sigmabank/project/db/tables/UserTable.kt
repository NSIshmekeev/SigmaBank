package org.sigmabank.project.db.tables

import org.jetbrains.exposed.sql.*

object UsersTable : Table("users") {
    val id = integer("id").autoIncrement()
    val username = varchar("username", 50).uniqueIndex()
    val passwordHash = varchar("password_hash", 255)
    val balance = double("balance").default(0.0)

    override val primaryKey = PrimaryKey(id)
}