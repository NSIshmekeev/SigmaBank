package org.sigmabank.project.models

import kotlinx.serialization.Serializable

@Serializable
data class AuthRequest(
    val username: String,
    val password: String
)

@Serializable
data class TokenResponse(
    val token: String
)

@Serializable
data class UserProfile(
    val username: String,
    val balance: Double
)

@Serializable
data class UserPublicInfo(val username: String)

@Serializable
data class TransferRequest(
    val toUsername: String,
    val amount: Double
)