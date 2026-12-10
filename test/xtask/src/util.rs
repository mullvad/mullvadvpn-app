use std::env;
use std::path::PathBuf;

use anyhow::Context;
use xshell::{Shell, cmd};

/// Returns the path to the root directory of the Cargo workspace.
pub fn project_root() -> PathBuf {
    let dir =
        env::var("CARGO_MANIFEST_DIR").unwrap_or_else(|_| env!("CARGO_MANIFEST_DIR").to_owned());
    PathBuf::from(dir).parent().unwrap().to_owned()
}

/// Returns the path to the target directory of the Cargo workspace (respecting any overrides).
pub fn target_dir(sh: &Shell) -> anyhow::Result<PathBuf> {
    if let Ok(target_dir) = std::env::var("CARGO_TARGET_DIR") {
        return Ok(PathBuf::from(target_dir));
    }
    let metadata = cmd!(sh, "cargo")
        .args(["metadata", "--format-version", "1", "--no-deps"])
        .output()?
        .stdout;
    let metadata: serde_json::Value =
        serde_json::from_slice(&metadata).context("cargo metadata's output")?;
    let dir = metadata["target_directory"]
        .as_str()
        .context("cargo metadata gave no target_directory")?;
    Ok(PathBuf::from(dir))
}
