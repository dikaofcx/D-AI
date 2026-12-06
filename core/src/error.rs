use thiserror::Error;

#[derive(Debug, Error)]
pub enum CoreError {
    #[error("invalid input: {0}")]
    Invalid(String),
    #[error("not found: {0}")]
    NotFound(String),
    #[error("permission denied: {0}")]
    PermissionDenied(String),
    #[error("provider error: {0}")]
    Provider(String),
    #[error("state error: {0}")]
    State(String),
    #[error("serialization error: {0}")]
    Serialization(String),
}

impl CoreError {
    pub fn code(&self) -> &'static str {
        match self {
            CoreError::Invalid(_) => "INVALID_INPUT",
            CoreError::NotFound(_) => "NOT_FOUND",
            CoreError::PermissionDenied(_) => "PERMISSION_DENIED",
            CoreError::Provider(_) => "PROVIDER_ERROR",
            CoreError::State(_) => "INVALID_STATE",
            CoreError::Serialization(_) => "SERIALIZATION_ERROR",
        }
    }
}

impl From<serde_json::Error> for CoreError {
    fn from(value: serde_json::Error) -> Self {
        CoreError::Serialization(value.to_string())
    }
}

pub type Result<T> = std::result::Result<T, CoreError>;
