use crate::Result;
use std::{env, path::PathBuf};

/// User permissions of the cache directory.
const PERMISSIONS: crate::UserPermissions = crate::UserPermissions {
    read: true,
    write: false,
    execute: true,
};

/// Create and return the default cache directory.
///
/// If `MULLVAD_CACHE_DIR` is set, that path is returned instead, but no directory is created.
pub fn cache_dir() -> Result<PathBuf> {
    if let Some(path) = env::var_os("MULLVAD_CACHE_DIR") {
        let path = PathBuf::from(path);
        crate::ensure_path_exists(&path)?;
        return Ok(path);
    }

    cfg_select! {
        unix => crate::unix::create_dir(get_cache_dir()?, Some(PERMISSIONS)),
        windows => {
            let path = crate::windows::data_dir()?.join("cache");
            crate::windows::create_privileged_directory(&path, PERMISSIONS)?;
            Ok(path)
        }
    }
}

pub fn get_cache_dir() -> Result<PathBuf> {
    match env::var_os("MULLVAD_CACHE_DIR") {
        Some(path) => Ok(PathBuf::from(path)),
        None => get_default_cache_dir(),
    }
}

#[cfg(target_os = "linux")]
pub fn get_default_cache_dir() -> Result<PathBuf> {
    let dir = PathBuf::from("/var/cache").join(crate::PRODUCT_NAME);
    Ok(dir)
}

#[cfg(windows)]
pub fn get_default_cache_dir() -> Result<PathBuf> {
    Ok(crate::windows::get_data_dir()?.join("cache"))
}

#[cfg(target_os = "macos")]
pub fn get_default_cache_dir() -> Result<PathBuf> {
    let dir = std::path::Path::new("/Library/Caches").join(crate::PRODUCT_NAME);
    Ok(dir)
}
