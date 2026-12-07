use crate::{Error, Result, UserPermissions};
use once_cell::sync::OnceCell;
use std::{
    collections::HashSet,
    ffi::c_void,
    io, iter, mem,
    os::windows::io::{
        AsHandle as _, AsRawHandle, BorrowedHandle, FromRawHandle as _, OwnedHandle,
    },
    path::{Path, PathBuf},
    ptr::{self, NonNull},
};
use widestring::{U16CString, WideCStr, u16cstr};
use windows_permissions::{
    Ace, Acl, LocalBox, SecurityDescriptor, Sid,
    constants::{AceType, SeObjectType, SecurityDescriptorControl, SecurityInformation},
    wrappers::{GetNamedSecurityInfo, SetNamedSecurityInfo},
};
use windows_sys::{
    Win32::{
        Foundation::{ERROR_INSUFFICIENT_BUFFER, ERROR_SUCCESS, GENERIC_READ, HANDLE, LUID, S_OK},
        Security::{
            self, AdjustTokenPrivileges,
            Authorization::{
                EXPLICIT_ACCESS_W, NO_MULTIPLE_TRUSTEE, SET_ACCESS, SetEntriesInAclW,
                TRUSTEE_IS_GROUP, TRUSTEE_IS_SID, TRUSTEE_W,
            },
            CreateWellKnownSid, EqualSid, GetTokenInformation, ImpersonateSelf,
            InitializeSecurityDescriptor, LUID_AND_ATTRIBUTES, LookupPrivilegeValueW,
            NO_INHERITANCE, RevertToSelf, SE_PRIVILEGE_ENABLED, SECURITY_ATTRIBUTES,
            SECURITY_DESCRIPTOR, SUB_CONTAINERS_AND_OBJECTS_INHERIT, SecurityImpersonation,
            SetSecurityDescriptorControl, SetSecurityDescriptorDacl, SetSecurityDescriptorGroup,
            SetSecurityDescriptorOwner, TOKEN_ADJUST_PRIVILEGES, TOKEN_DUPLICATE,
            TOKEN_IMPERSONATE, TOKEN_PRIVILEGES, TOKEN_QUERY, TOKEN_USER, TokenUser,
            WinAuthenticatedUserSid, WinBuiltinAdministratorsSid, WinLocalSystemSid,
        },
        Storage::FileSystem::{
            CreateDirectoryW, FILE_ALL_ACCESS, FILE_GENERIC_EXECUTE, FILE_GENERIC_READ,
            FILE_GENERIC_WRITE, MAX_SID_SIZE,
        },
        System::{
            Com::CoTaskMemFree,
            ProcessStatus::EnumProcesses,
            SystemServices::SECURITY_DESCRIPTOR_REVISION,
            Threading::{
                GetCurrentThread, OpenProcess, OpenProcessToken, OpenThreadToken,
                PROCESS_QUERY_INFORMATION,
            },
        },
        UI::Shell::{
            FOLDERID_LocalAppData, FOLDERID_System, KF_FLAG_DEFAULT, SHGetKnownFolderPath,
        },
    },
    core::GUID,
};

pub const PRODUCT_NAME: &str = "Mullvad VPN";

/// Get the path to the daemon data directory, creating it if it doesn't exist.
///
/// The following permissions are enforced:
/// - The directory is NOT writable by anyone other than SYSTEM.
/// - The directory is readable & executable by any authenticated user.
///
/// # Errors
/// This functions returns `Err`:
/// - A syscall unexpectedly errors.
/// - If the directory exists, but has unexpected permissions.
pub fn data_dir() -> Result<PathBuf> {
    let path = get_data_dir()?;

    let user_permissions = UserPermissions {
        read: true,
        write: false, // no write-access for normal users
        execute: true,
    };

    let admin = Sid::well_known_sid(WinBuiltinAdministratorsSid as u32)
        .expect("Well-known administrator SID exists");

    let dacl = build_acl(user_permissions)?;

    // We assume that allusersprofile_dir exists
    create_or_get_dir_with_dacl(&path, &admin, &admin, &dacl)?;
    Ok(path)
}

/// Get the path to the daemon data directory in `C:\ProgramData`.
///
/// Use [`data_dir`] if you intend to access this directory for any reason.
pub fn get_data_dir() -> Result<PathBuf> {
    Ok(get_allusersprofile_dir()?.join(PRODUCT_NAME))
}

pub fn get_allusersprofile_dir() -> Result<PathBuf> {
    match std::env::var_os("ALLUSERSPROFILE") {
        Some(dir) => Ok(PathBuf::from(&dir)),
        None => Err(Error::NoProgramDataDir),
    }
}

/// Create a dir with the specified user-permissions,
/// or validate an existing dir against those permissions.
///
/// The following permissions are enforced:
/// - The "Administrators" group have full read/write access.
/// - The "Authenticated users" group have permissions set according to `user_permissions`.
///
/// # Errors
/// This functions returns `Err`:
/// - A syscall unexpectedly errors.
/// - If the directory exists, but has unexpected permissions.
fn create_or_get_dir_with_dacl(path: &Path, owner: &Sid, group: &Sid, dacl: &Acl) -> Result<()> {
    let Err(err) = create_dir_with_dacl(path, owner, group, dacl) else {
        return Ok(());
    };

    let Error::CreateDirFailed(_, src) = &err else {
        return Err(err);
    };

    if src.kind() != io::ErrorKind::AlreadyExists {
        return Err(err);
    }

    // A file already exists at `path`.
    // Check whether it has the expected security descriptor.

    let sd = get_file_sd(
        &path,
        SecurityInformation::Dacl | SecurityInformation::Owner | SecurityInformation::Group,
    )?;
    let control = sd.control();

    let err = |s: &str| {
        Err(Error::CreateDirFailed(
            format!("A directory {s} exists"),
            io::ErrorKind::AlreadyExists.into(),
        ))
    };

    // Check the owner and group.
    if sd.owner() != Some(owner) {
        return err("with incorrect owner");
    }
    if sd.group() != Some(group) {
        return err("with incorrect group");
    }

    // We explicitly deny inherited DACLs. If this SD does not, it's not ours.
    if !control.contains(SecurityDescriptorControl::DaclProtected) {
        return err("without SE_DACL_PROTECED");
    }

    if let Some(actual_dacl) = sd.dacl()
        && acls_are_equal(&dacl, &actual_dacl)
    {
        // The owner, group, and ACL is equal to the one we set.
        // Assuming that the ACL itself prevents unprivileged users from changing it,
        // we can safely assume that this folder hasn't been tampered with by such a user.
        Ok(())
    } else {
        err("with an unexpected ACL")
    }
}

/// Create a directory with a specified access control list.
///
/// Will return [`io::ErrorKind::AlreadyExists`] if the directory already exists,
/// in this case the existing directory's ACL will be **unchanged**.
fn create_dir_with_dacl(path: &Path, owner: &Sid, group: &Sid, acl: &Acl) -> Result<()> {
    let wpath = U16CString::from_os_str(path)?;

    let mut security_descriptor = SECURITY_DESCRIPTOR::default();

    // SAFETY: This function is trivially safe.
    let success = unsafe {
        InitializeSecurityDescriptor(
            (&raw mut security_descriptor).cast::<c_void>(),
            SECURITY_DESCRIPTOR_REVISION,
        )
    };
    if success == 0 {
        return Err(Error::CreateDirFailed(
            format!("InitializeSecurityDescriptor(...)"),
            io::Error::last_os_error(),
        ));
    }

    // SAFETY: security_descriptor has been initialized. ACL is valid.
    // SAFETY: TODO: ACL members must be in "absolute format" (pointers, not offsets). How do we know whether this is the case?
    let success = unsafe {
        SetSecurityDescriptorDacl(
            (&raw mut security_descriptor).cast::<c_void>(),
            true.into(), // DACL is present
            (&raw const *acl).cast::<Security::ACL>(),
            false.into(), // DACL is not defaulted; it's user-specified
        )
    };
    if success == 0 {
        return Err(Error::CreateDirFailed(
            format!("SetSecurityDescriptorDacl(...)"),
            io::Error::last_os_error(),
        ));
    }

    let success = unsafe {
        SetSecurityDescriptorOwner(
            (&raw mut security_descriptor).cast::<c_void>(),
            (owner as *const Sid).cast::<c_void>().cast_mut(),
            false.into(), // Owner is not defaulted
        )
    };
    if success == 0 {
        return Err(Error::CreateDirFailed(
            format!("SetSecurityDescriptorOwner(...)"),
            io::Error::last_os_error(),
        ));
    }

    let success = unsafe {
        SetSecurityDescriptorGroup(
            (&raw mut security_descriptor).cast::<c_void>(),
            (group as *const Sid).cast::<c_void>().cast_mut(),
            false.into(), // Owner is not defaulted
        )
    };
    if success == 0 {
        return Err(Error::CreateDirFailed(
            format!("SetSecurityDescriptorGroup(...)"),
            io::Error::last_os_error(),
        ));
    }

    let success = unsafe {
        SetSecurityDescriptorControl(
            (&raw mut security_descriptor).cast::<c_void>(),
            SecurityDescriptorControl::DaclProtected.bits(),
            SecurityDescriptorControl::DaclProtected.bits(),
        )
    };
    if success == 0 {
        return Err(Error::CreateDirFailed(
            format!("SetSecurityDescriptorControl(...)"),
            io::Error::last_os_error(),
        ));
    }

    let attrs = SECURITY_ATTRIBUTES {
        nLength: size_of::<SECURITY_ATTRIBUTES>() as u32,
        lpSecurityDescriptor: (&raw mut security_descriptor).cast::<c_void>(),
        bInheritHandle: false.into(),
    };

    // SAFETY: Pointers are valid.
    let success = unsafe { CreateDirectoryW(wpath.as_ptr(), &raw const attrs) };
    if success == 0 {
        return Err(Error::CreateDirFailed(
            format!("CreateDirectoryW({path:?})"),
            io::Error::last_os_error(),
        ));
    }

    Ok(())
}

/// Create a directory at `path`.
///
/// Parent directories are created as-needed.
/// If `user_permissions` is None, directory permissions are inherited from their parent.
/// If `user_permissions` is Some, the directory is configured as:
/// - Full access by SYSTEM
/// - Limited access according to `user_permissions` by any authenticated user.
///
/// Only directories that do not already exist and the leaf directory
/// will have their permissions set.
// TODO: that last part might not be true.
pub fn create_dir(path: PathBuf, user_permissions: Option<UserPermissions>) -> Result<PathBuf> {
    if let Some(user_permissions) = user_permissions {
        create_dir_recursive_with_permissions(&path, user_permissions)?;
    } else {
        std::fs::create_dir_all(&path).map_err(|e| {
            Error::CreateDirFailed(
                format!("Could not create directory at {}", path.display()),
                e,
            )
        })?;
    }
    Ok(path)
}

impl UserPermissions {
    fn flags(self) -> u32 {
        // NOTE: avoid using GENERIC_READ and friends. They are mapped to other values by Windows.
        let mut flags = 0;
        if self.read {
            flags |= FILE_GENERIC_READ;
        }
        if self.write {
            flags |= FILE_GENERIC_WRITE;
        }
        if self.execute {
            flags |= FILE_GENERIC_EXECUTE;
        }
        flags
    }
}

/// If directory at path already exists, set permissions for it.
/// If directory at path don't exist but parent does, create directory and set permissions.
/// If parent directory at path does not exist then recurse and create parent directory and set
/// permissions for it, then create child directory and set permissions.
/// This does not set permissions for parent directories that already exists.
// TODO: Last sentence^ clause can be violated by a race condition. See TODO below.
fn create_dir_recursive_with_permissions(
    path: &Path,
    user_permissions: UserPermissions,
) -> Result<()> {
    // No directory to create
    if path == Path::new("") {
        return Ok(());
    }

    match std::fs::create_dir(path) {
        Ok(()) => {
            return set_security_permissions(path, user_permissions);
        }
        // Could not find parent directory, try creating parent
        Err(e) if e.kind() == io::ErrorKind::NotFound => (),
        // Directory already exists, set permissions
        // TODO: if parent directory was created in-between this branch, and the NotFound branch
        // of the previous recursion, we will clobber the permissions of `path` here.
        // Might not be an issue in practice, but definitely a code smell.
        // TODO: `path.is_dir()` follows symlinks. This is very bad.
        Err(e) if e.kind() == io::ErrorKind::AlreadyExists && path.is_dir() => {
            return set_security_permissions(path, user_permissions);
        }
        Err(e) => {
            return Err(Error::CreateDirFailed(
                format!("Could not create directory at {}", path.display()),
                e,
            ));
        }
    }

    match path.parent() {
        // Create parent directory
        Some(parent) => create_dir_recursive_with_permissions(parent, user_permissions)?,
        None => {
            // Reached the top of the tree but when creating directories only got NotFound for some
            // reason
            return Err(Error::CreateDirFailed(
                path.display().to_string(),
                io::Error::other("reached top of directory tree but could not create directory"),
            ));
        }
    }

    std::fs::create_dir(path).map_err(|e| Error::CreateDirFailed(path.display().to_string(), e))?;
    set_security_permissions(path, user_permissions)
}

/// Recursively creates directories for the given path with permissions that give full access to
/// admins and read only access to authenticated users. If any of the directories already exist this
/// will not return an error, instead it will apply the permissions and if successful return Ok(()).
pub fn create_privileged_directory(path: &Path) -> Result<()> {
    create_dir_recursive_with_permissions(path, UserPermissions::read_only())
}

/// Get the security descriptor of a file.
fn get_file_sd(path: &Path, si: SecurityInformation) -> Result<LocalBox<SecurityDescriptor>> {
    let mut retry = true;
    loop {
        let result = GetNamedSecurityInfo(path, SeObjectType::SE_FILE_OBJECT, si);

        // GetNamedSecurityInfo is racey. It may fail randomly with ERROR_INSUFFICIENT_BUFFER.
        // Retry once if we hit this case.
        // https://learn.microsoft.com/en-us/windows/win32/api/aclapi/nf-aclapi-getnamedsecurityinfow
        if retry
            && let Err(e) = &result
            && e.raw_os_error() == Some(ERROR_INSUFFICIENT_BUFFER as i32)
        {
            retry = false;
            continue;
        }

        return result.map_err(|e| {
            Error::GetDirPermissionFailed(
                format!("Could not security desciptor for file: {path:?}"),
                e,
            )
        });
    }
}

/// Iterate over the ACEs in an ACL
fn acl_entries(acl: &Acl) -> impl Iterator<Item = &Ace> {
    let mut i = 0..;
    iter::from_fn(move || {
        let i = i.next()?;
        acl.get_ace(i)
    })
}

/// Check whether a DACL can be trivially sorted into its canonical form.
///
/// This is the case for an ACL where all `deny`-entries come before all `allow`-entries.
///
/// Any ACL which follows this order can be trivially canonicalized by sorting, which
/// allows for easy comparison between two ACLs. Otherwise, if `deny` and `allow`-rules
/// intermingle, an ACL should not be sorted, as this may change its semantic meaning.
///
/// Additionally, this function returns `false` if it encounters any ACEs that you would
/// not expect to see in a normal NTFS directory DACL.
fn directory_dacl_is_sortable(acl: &Acl) -> bool {
    #[derive(PartialEq, Eq)]
    enum AceGroup {
        Deny,
        Allow,
    }

    fn ace_group(ace: &Ace) -> Option<AceGroup> {
        match ace.ace_type() {
            AceType::ACCESS_ALLOWED_ACE_TYPE => Some(AceGroup::Allow),
            AceType::ACCESS_DENIED_ACE_TYPE => Some(AceGroup::Deny),
            _ => None, // unsupported ACE type
        }
    }

    let order = [AceGroup::Deny, AceGroup::Allow];

    let mut order = order.into_iter();
    let mut expected = order.next().unwrap();

    for ace in acl_entries(acl) {
        let Some(ty) = ace_group(ace) else {
            // If the ACL contains any unsupported `AceType`s, assume it's not sortable.
            return false;
        };

        while ty != expected {
            match order.next() {
                Some(next) => expected = next,
                // ACL is not in `deny -> allow` form
                None => return false,
            }
        }
    }

    true // ACL is in `deny -> allow` form
}

/// Check if two ACLs are semantically equal.
///
/// This is not a perfect implementation. Some ACLs which are
/// semantically equal may be incorrectly classified as not equal.
///
/// A notable example is ACLs which contain ACEs inherited from parent folders.
fn acls_are_equal(acl1: &Acl, acl2: &Acl) -> bool {
    if !(directory_dacl_is_sortable(acl1) && directory_dacl_is_sortable(acl2)) {
        return acls_are_exactly_equal(acl1, acl2);
    }

    // Compare ACLs by converting the ACE lists into sets.
    // This handles ACLs with different sorting, and ignores duplicate
    // entries which don't change the semantic meaning of the ACL.
    let [acl1, acl2] = [acl1, acl2].map(|acl| {
        acl_entries(acl)
            .map(|ace| (ace.sid(), ace.ace_type() as u8, ace.flags(), ace.mask()))
            .collect::<HashSet<_>>()
    });

    acl1 == acl2
}

/// Check if two ACLs are exactly equal.
fn acls_are_exactly_equal(acl1: &Acl, acl2: &Acl) -> bool {
    if acl1.len() != acl2.len() {
        return false;
    }

    (0..acl1.len()).all(|i| {
        let ace1 = acl1.get_ace(i);
        let ace2 = acl2.get_ace(i);

        let (Some(ace1), Some(ace2)) = (ace1, ace2) else {
            return false;
        };

        let ace1 = (ace1.sid(), ace1.ace_type(), ace1.flags(), ace1.mask());
        let ace2 = (ace2.sid(), ace2.ace_type(), ace2.flags(), ace2.mask());

        ace1 == ace2
    })
}

/// Build a windows ACL (Access Control List)
///
// TODO: explain what this function does
fn build_acl(user_permissions: UserPermissions) -> Result<LocalBox<Acl>> {
    fn new_explicit_access_entry(sid: &Sid, access_permissions: u32) -> EXPLICIT_ACCESS_W {
        EXPLICIT_ACCESS_W {
            grfAccessPermissions: access_permissions,
            grfAccessMode: SET_ACCESS,
            grfInheritance: NO_INHERITANCE | SUB_CONTAINERS_AND_OBJECTS_INHERIT,
            Trustee: TRUSTEE_W {
                pMultipleTrustee: ptr::null_mut(),
                MultipleTrusteeOperation: NO_MULTIPLE_TRUSTEE,
                TrusteeForm: TRUSTEE_IS_SID,
                TrusteeType: TRUSTEE_IS_GROUP,
                // Note that despite the name, pointee can be a SID *or* a string. FFI is just bad.
                // Note that despite the type, this value is not actually mutated. FFI is just bad.
                ptstrName: (&raw const *sid).cast::<u16>().cast_mut(),
            },
        }
    }

    // Grant admin user full access
    let admin_sid = Sid::well_known_sid(WinBuiltinAdministratorsSid as u32)
        .expect("Well-known administrator SID exists");

    let admin_ea = new_explicit_access_entry(&admin_sid, FILE_ALL_ACCESS);

    // Grant authenticated user the specified access
    let au_sid =
        Sid::well_known_sid(WinAuthenticatedUserSid as u32).expect("Well-known AU-SID exists");
    let authenticated_users_ea = new_explicit_access_entry(&au_sid, user_permissions.flags());

    let ea_entries = [authenticated_users_ea, admin_ea];
    let mut new_dacl = ptr::null_mut();

    // Build ACL from access entries.
    // SAFETY: `ea_entries` is valid for reads of `ea_entries.len()` elements
    // `new_dacl` is a valid pointer to an ACL pointer
    let result = unsafe {
        SetEntriesInAclW(
            u32::try_from(ea_entries.len()).expect("number of entries fits in u32"),
            ea_entries.as_ptr(),
            ptr::null(),
            &raw mut new_dacl,
        )
    };

    if result != ERROR_SUCCESS {
        return Err(Error::SetDirPermissionFailed(
            String::from("SetEntriesInAclW failed"),
            io::Error::from_raw_os_error(
                i32::try_from(result).expect("result does not fit in i32"),
            ),
        ));
    }

    let new_dacl = NonNull::new(new_dacl).expect("SetEntriesInAclW creates an ACL on success");
    let new_dacl = new_dacl.cast::<Acl>();
    // SAFETY: new_dacl is a valid ACL pointer initialized by SetEntriesInAclW. We own it.
    let new_dacl = unsafe { LocalBox::from_raw(new_dacl) };
    Ok(new_dacl)
}

/// Sets security permissions for path such that admin has full ownership and access while
/// authenticated users have the access specified by `user_permissions`.
fn set_security_permissions(path: &Path, user_permissions: UserPermissions) -> Result<()> {
    let security_information = SecurityInformation::Dacl
        | SecurityInformation::ProtectedDacl
        | SecurityInformation::Group
        | SecurityInformation::Owner;
    let admin_sid = Sid::well_known_sid(WinBuiltinAdministratorsSid as u32)
        .expect("Well-known administrator SID exists");
    let new_dacl = build_acl(user_permissions)?;

    // SAFETY: All pointers are valid.
    // Note that admin_sid is not actually mutated, the PSID
    // type is simply *mut because the windows FFI is bad.
    SetNamedSecurityInfo(
        path,
        SeObjectType::SE_FILE_OBJECT,
        security_information,
        Some(&*admin_sid),
        Some(&*admin_sid),
        Some(&*new_dacl),
        None,
    )
    .map_err(|e| Error::SetDirPermissionFailed(String::from("SetNamedSecurityInfoW failed"), e))?;

    Ok(())
}

/// Get local AppData path for the system service user.
pub fn get_system_service_appdata() -> io::Result<PathBuf> {
    static APPDATA_PATH: OnceCell<PathBuf> = OnceCell::new();

    APPDATA_PATH
        .get_or_try_init(|| {
            let join_handle = std::thread::spawn(|| {
                impersonate_self(|| {
                    let user_token = get_system_user_token()?;
                    get_known_folder_path(
                        &FOLDERID_LocalAppData,
                        KF_FLAG_DEFAULT,
                        user_token.as_ref().map(|t| t.as_handle()),
                    )
                })
                .or_else(|error| {
                    log::error!("Failed to get AppData path: {error}");
                    infer_appdata_from_system_directory()
                })
            });
            join_handle.join().expect("ImpersonateSelf should succeed")
        })
        .cloned()
}

/// Get user token for the system service user. Requires elevated privileges to work.
/// Useful for deducing the config path for the daemon on Windows when running as a user that
/// isn't the system service.
/// If the current user is system, this function succeeds and returns a NULL handle
fn get_system_user_token() -> io::Result<Option<OwnedHandle>> {
    let thread_token = get_current_thread_token()?;

    if is_local_system_user_token(&thread_token)? {
        return Ok(None);
    }

    let system_debug_priv = u16cstr!("SeDebugPrivilege");
    adjust_token_privilege(&thread_token, system_debug_priv, true)?;

    let find_result = find_process(|process_handle| {
        let process_token = open_process_token(
            &process_handle,
            GENERIC_READ | TOKEN_IMPERSONATE | TOKEN_DUPLICATE,
        )
        .ok()?;

        match is_local_system_user_token(&process_token) {
            Ok(true) => Some(process_token),
            _ => None,
        }
    });

    if let Err(err) = adjust_token_privilege(&thread_token, system_debug_priv, false) {
        log::error!("Failed to drop SeDebugPrivilege: {}", err);
    }

    find_result.map(Some)
}

fn open_process_token(process: &impl AsRawHandle, access: u32) -> io::Result<OwnedHandle> {
    let mut process_token = ptr::null_mut();
    // SAFETY: `process` is a valid handle
    if unsafe { OpenProcessToken(process.as_raw_handle(), access, &raw mut process_token) } == 0 {
        return Err(io::Error::last_os_error());
    }
    // SAFETY: `process_token` is a valid handle since `OpenProcessToken` succeeded
    Ok(unsafe { OwnedHandle::from_raw_handle(process_token) })
}

/// If all else fails, infer the AppData path from the system directory.
fn infer_appdata_from_system_directory() -> io::Result<PathBuf> {
    let mut sysdir = get_known_folder_path(&FOLDERID_System, KF_FLAG_DEFAULT, None)?;
    sysdir.extend(["config", "systemprofile", "AppData", "Local"]);
    Ok(sysdir)
}

fn get_current_thread_token() -> std::io::Result<OwnedHandle> {
    let mut token_handle: HANDLE = ptr::null_mut();
    // SAFETY: `GetCurrentThread` always returns a valid handle
    if unsafe {
        OpenThreadToken(
            GetCurrentThread(),
            TOKEN_ADJUST_PRIVILEGES | TOKEN_QUERY,
            0,
            &raw mut token_handle,
        )
    } == 0
    {
        return Err(std::io::Error::last_os_error());
    }
    // SAFETY: `token_handle` is a valid handle since `OpenThreadToken` succeeded
    Ok(unsafe { OwnedHandle::from_raw_handle(token_handle) })
}

/// Run provided closure in the security context of the calling process' impersonation token.
///
/// # Panics
///
/// If privileges can not be dropped after running `func`, the running process is shut down.
fn impersonate_self<T>(func: impl FnOnce() -> io::Result<T>) -> io::Result<T> {
    // SAFETY: SecurityImpersonation is a valid ImpersonationLevel.
    if unsafe { ImpersonateSelf(SecurityImpersonation) } == 0 {
        return Err(std::io::Error::last_os_error());
    }

    let result = func();

    // SAFETY: Must be called after a successful call to ImpersonateSelf.
    if unsafe { RevertToSelf() } == 0 {
        // The Windows documentation *strongly* suggest that the process should shut down if
        // RevertToSelf fails. A failure to do so means that the current process keep running in
        // an unintended context.
        log::error!("RevertToSelf failed: {}", io::Error::last_os_error());
        panic!("RevertToSelf failed. Aborting");
    }

    result
}

fn adjust_token_privilege(
    token_handle: &impl AsRawHandle,
    privilege: &WideCStr,
    enable: bool,
) -> std::io::Result<()> {
    let mut privilege_luid = LUID::default();

    // SAFETY: `privilege` is a valid null-terminated string, and `privilege_luid` points to a LUID
    if unsafe { LookupPrivilegeValueW(ptr::null(), privilege.as_ptr(), &raw mut privilege_luid) }
        == 0
    {
        return Err(std::io::Error::last_os_error());
    }

    let privileges = TOKEN_PRIVILEGES {
        PrivilegeCount: 1,
        Privileges: [LUID_AND_ATTRIBUTES {
            Luid: privilege_luid,
            Attributes: if enable { SE_PRIVILEGE_ENABLED } else { 0 },
        }],
    };
    // SAFETY: All pointers are valid
    let result = unsafe {
        AdjustTokenPrivileges(
            token_handle.as_raw_handle(),
            0,
            &raw const privileges,
            0,
            ptr::null_mut(),
            ptr::null_mut(),
        )
    };
    // Terrible interface.
    //  Odd 2018
    let last_error = std::io::Error::last_os_error();
    if result == 0 || last_error.raw_os_error() != Some(ERROR_SUCCESS as i32) {
        return Err(last_error);
    }

    Ok(())
}

/// Get the path for a known Windows folder, with an optional user token.
///
/// `folder_id` must point to a valid KNOWNFOLDERID, or this will return an error.
pub fn get_known_folder_path(
    folder_id: &GUID,
    flags: i32,
    user_token: Option<BorrowedHandle<'_>>,
) -> io::Result<PathBuf> {
    let mut path_ptr: windows_sys::core::PWSTR = ptr::null_mut();
    // SAFETY: `folder_id` is a valid GUID;
    // null token uses the calling thread's identity; `&mut path_ptr` is a
    // stack-local for the API to fill in with a CoTaskMem-allocated PWSTR.
    let status = unsafe {
        SHGetKnownFolderPath(
            folder_id,
            flags as u32,
            user_token
                .map(|h| h.as_raw_handle())
                .unwrap_or(ptr::null_mut()),
            &raw mut path_ptr,
        )
    };

    let result = if status == S_OK {
        // SAFETY: on success `path_ptr` points to a null-terminated wide
        // string allocated by `SHGetKnownFolderPath`, valid until the
        // `CoTaskMemFree` below.
        let wide = unsafe { WideCStr::from_ptr_str(path_ptr) };
        Ok(PathBuf::from(wide.to_os_string()))
    } else {
        Err(io::Error::from_raw_os_error(status))
    };

    // `SHGetKnownFolderPath` requires the caller to free the buffer even on
    // failure (the API may allocate before returning an error code). A null
    // `path_ptr` is a documented no-op for `CoTaskMemFree`.
    // SAFETY: `path_ptr` was either allocated by `SHGetKnownFolderPath`
    // (CoTaskMem) or is null; either way `CoTaskMemFree` is sound.
    unsafe { CoTaskMemFree(path_ptr.cast()) };
    result
}

/// Enumerate over all processes until `handle_process` returns a result or until there are
/// no more processes left. In the latter case, an error is returned.
fn find_process<T>(handle_process: impl Fn(BorrowedHandle<'_>) -> Option<T>) -> io::Result<T> {
    let mut pid_buffer = vec![0u32; 2048];
    let mut num_procs: u32 =
        u32::try_from(pid_buffer.len()).expect("Number of processes IDs fit in u32");

    let bytes_available = num_procs * (mem::size_of::<u32>() as u32);
    let mut bytes_written = 0;

    // SAFETY: `pid_buffer` is valid for writes of `bytes_available` bytes
    if unsafe {
        EnumProcesses(
            pid_buffer.as_mut_ptr(),
            bytes_available,
            &raw mut bytes_written,
        )
    } == 0
    {
        return Err(io::Error::last_os_error());
    }

    num_procs = bytes_written / (mem::size_of::<u32>() as u32);
    pid_buffer.resize(num_procs as usize, 0);

    pid_buffer
        .into_iter()
        .find_map(|process| {
            // SAFETY: Trivially safe
            let process_handle = unsafe { OpenProcess(PROCESS_QUERY_INFORMATION, 0, process) };
            if process_handle.is_null() {
                return None;
            }
            // SAFETY: `process_handle` is a valid handle since `OpenProcess` succeeded
            let process_handle = unsafe { OwnedHandle::from_raw_handle(process_handle) };
            handle_process(process_handle.as_handle())
        })
        .ok_or(io::Error::new(
            io::ErrorKind::NotFound,
            "Could not find matching process",
        ))
}

fn is_local_system_user_token(token: &impl AsRawHandle) -> io::Result<bool> {
    let mut token_info = vec![0u8; 1024];

    loop {
        let mut returned_info_len = 0;

        // SAFETY: `token` is a valid handle, and `token_info` is valid for writes of
        // `token_info.len()` bytes
        let info_result = unsafe {
            GetTokenInformation(
                token.as_raw_handle(),
                TokenUser,
                token_info.as_mut_ptr().cast::<c_void>(),
                u32::try_from(token_info.len()).expect("len must fit in u32"),
                &raw mut returned_info_len,
            )
        };

        let err = io::Error::last_os_error();
        if info_result == 0 && err.raw_os_error() != Some(ERROR_INSUFFICIENT_BUFFER as i32) {
            log::error!("Failed to obtain token information: {}", err);
            return Err(err);
        }

        token_info.resize(
            usize::try_from(returned_info_len).expect("u32 must fit in usize"),
            0,
        );
        if info_result != 0 {
            break;
        }
    }

    // SAFETY: We specified `TokenUser` as the class, so that is what GetTokenInformation should
    // return. This reference is valid for as long as `token_info` is valid.
    let token_user = unsafe { &*(token_info.as_mut_ptr() as *const TOKEN_USER) };

    let mut local_system_sid = [0u8; MAX_SID_SIZE as usize];
    let mut local_system_size =
        u32::try_from(local_system_sid.len()).expect("local_system_sid length fits in u32");

    // SAFETY: `local_system_sid` is valid for writes of `local_system_size` bytes
    if unsafe {
        CreateWellKnownSid(
            WinLocalSystemSid,
            std::ptr::null_mut(),
            local_system_sid.as_mut_ptr().cast::<c_void>(),
            &raw mut local_system_size,
        )
    } == 0
    {
        let err = io::Error::last_os_error();
        log::error!("CreateWellKnownSid failed: {}", err);
        return Err(err);
    }

    // SAFETY: Both arguments point to valid security identifiers
    Ok(unsafe {
        EqualSid(
            token_user.User.Sid,
            local_system_sid.as_mut_ptr().cast::<c_void>(),
        )
    } != 0)
}

#[cfg(test)]
mod tests {
    use tempfile::tempdir;

    use super::*;
    use crate::UserPermissions;

    /// Test that we can
    /// 1. Create a directory with a custom ACL.
    /// 2. Read back that ACL and confirm it's the same one.
    #[test]
    #[ignore] // this test must be run as administrator
    fn create_dir_sec() {
        let user_perms = UserPermissions {
            read: true,
            write: false,
            execute: true,
        };
        let tempdir = tempdir().unwrap();
        let path = tempdir.path().join("dir_with_custom_acl");
        let dacl = build_acl(user_perms).unwrap();
        let users = Sid::well_known_sid(WinBuiltinAdministratorsSid as u32).unwrap();
        create_dir_with_dacl(&path, &users, &users, &dacl).expect("can create dir with acl");
        create_or_get_dir_with_dacl(&path, &users, &users, &dacl)
            .expect("dir exists with the correct permissions");
        let sddl = get_file_sd(
            &path,
            // Get everything except Sacl and Backup
            (SecurityInformation::Sacl | SecurityInformation::Backup).complement(),
        )
        .expect("Get SecurityInformation")
        .as_sddl()
        .unwrap();
        let sddl = sddl.into_string().unwrap();
        let expected = "O:BAG:BAD:P(A;OICI;0x1200a9;;;AU)(A;OICI;FA;;;BA)";
        assert_eq!(expected, &sddl);
    }

    #[test]
    fn acl_neq() {
        let user_perms1 = UserPermissions {
            read: true,
            write: false,
            execute: true,
        };
        let user_perms2 = UserPermissions {
            read: true,
            write: true,
            execute: true,
        };
        let acl1 = build_acl(user_perms1).unwrap();
        let acl2 = build_acl(user_perms2).unwrap();
        assert!(!acls_are_equal(&acl1, &acl2));
    }
}
