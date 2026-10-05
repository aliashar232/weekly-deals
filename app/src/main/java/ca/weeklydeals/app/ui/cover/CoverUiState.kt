package ca.weeklydeals.app.ui.cover

enum class CoverStatus { Ready, Loading, Error }

data class CoverUiState(
    val status: CoverStatus = CoverStatus.Ready,
    val message: String? = null,
)
