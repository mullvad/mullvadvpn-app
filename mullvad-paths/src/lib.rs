#![cfg(not(target_os = "android"))]

use std::path::{Path, PathBuf};
use std::{fs, io};

#[cfg(windows)]
pub mod windows;

#[cfg(windows)]
pub use windows::PRODUCT_NAME;

#[cfg(unix)]
mod unix;

#[cfg(unix)]
pub use unix::PRODUCT_NAME;

pub type Result<T> = std::result::Result<T, Error>;

#[derive(thiserror::Error, Debug)]
pub enum Error {
    #[error("Failed to create directory {0}")]
    CreateDirFailed(String, #[source] io::Error),

    #[error("File or directory does not exist: {0:?}")]
    FileNotFound(PathBuf, #[source] io::Error),

    #[error("Failed to remove directory {0}")]
    RemoveDir(String, #[source] io::Error),

    #[error("Failed to get directory permissions on {0}")]
    GetDirPermissionFailed(String, #[source] io::Error),

    #[error("Failed to set directory permissions on {0}")]
    SetDirPermissionFailed(String, #[source] io::Error),

    #[error("Not able to find requested directory")]
    FindDirError(#[source] io::Error),

    #[cfg(windows)]
    #[error("Missing %ALLUSERSPROFILE% environment variable")]
    NoProgramDataDir,

    #[cfg(windows)]
    #[error("Failed to create security attributes")]
    GetSecurityAttributes(#[source] io::Error),

    #[cfg(windows)]
    #[error(transparent)]
    ContainsNul(#[from] widestring::error::ContainsNul<u16>),

    #[error("Device data directory has not been set")]
    NoDataDir,
}

#[derive(Clone, Copy)]
pub struct UserPermissions {
    pub read: bool,
    pub write: bool,
    pub execute: bool,
}

impl UserPermissions {
    pub fn read_only() -> Self {
        UserPermissions {
            read: true,
            write: false,
            execute: false,
        }
    }
}

/// Call [`fs::create_dir`], but do not error on [`io::ErrorKind::AlreadyExists`].
///
/// This function does not set any permissions the newly created folder.
/// You should only use this in a location where the directory will inherit acceptable permissions.
pub fn create_dir_if_not_exists(path: &Path) -> Result<()> {
    fs::create_dir(path)
        .or_else(|e| match e.kind() {
            io::ErrorKind::AlreadyExists => Ok(()),
            _anything_else => Err(e),
        })
        .map_err(|e| Error::CreateDirFailed(path.to_string_lossy().to_string(), e))
}

/// Return [`Error::FileNotFound`] if a path does not exist.
pub fn ensure_path_exists(path: &Path) -> Result<()> {
    if path.exists() {
        Ok(())
    } else {
        Err(Error::FileNotFound(
            path.into(),
            io::ErrorKind::NotFound.into(),
        ))
    }
}

mod cache;
pub use crate::cache::{cache_dir, get_cache_dir, get_default_cache_dir};

mod logs;
pub use crate::logs::{frontend_log_dir, get_default_log_dir, get_log_dir, log_dir};

pub mod resources;
pub use crate::resources::{get_default_resource_dir, get_resource_dir};

mod rpc_socket;
pub use crate::rpc_socket::{get_default_rpc_socket_path, get_rpc_socket_path};

mod settings;
pub use crate::settings::{get_default_settings_dir, settings_dir};
