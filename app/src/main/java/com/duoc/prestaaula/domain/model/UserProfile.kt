package com.duoc.prestaaula.domain.model

import com.duoc.prestaaula.data.local.entity.Role

data class UserProfile(val id: Long, val name: String, val email: String, val role: Role)
