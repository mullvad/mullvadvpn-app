use std::{
    collections::{HashMap, VecDeque},
    time::Instant,
};

// Account conservatively for both PID maps and the ordering deque, including
// retained spare capacity after removals. The factor of four covers table load,
// control bytes and growth at the 4096-packet upper bound; it is an estimate,
// not a guarantee about allocator bookkeeping outside Rust's reported capacity.
fn index_reservation<T>() -> usize {
    4096 * 4 * (std::mem::size_of::<(i32, Bucket<T>)>() + std::mem::size_of::<(i32, u64)>() + 32)
        + 4096 * 2 * std::mem::size_of::<i32>()
}

pub(super) struct Pending<T> {
    buckets: HashMap<i32, Bucket<T>>,
    order: VecDeque<i32>,
    count: usize,
    bytes: usize,
    deadline: Option<Instant>,
    deadline_dirty: bool,
}

struct Bucket<T> {
    entries: VecDeque<(T, usize, Instant)>,
    bytes: usize,
    deadline: Instant,
}

impl<T> Pending<T> {
    pub(super) fn expire_pid(&mut self, pid: i32, now: Instant) -> usize {
        let before = self.count;
        if let Some(bucket) = self.buckets.get_mut(&pid) {
            let old_deadline = bucket.deadline;
            bucket.entries.retain(|(_, bytes, deadline)| {
                if now >= *deadline {
                    bucket.bytes -= *bytes;
                    self.bytes -= *bytes;
                    self.count -= 1;
                    false
                } else {
                    true
                }
            });
            if bucket.entries.is_empty() {
                let bucket = self.buckets.remove(&pid).unwrap();
                self.bytes -= bucket.bytes;
                self.order.retain(|entry| *entry != pid);
                if self.deadline == Some(old_deadline) {
                    self.deadline_dirty = true;
                }
            } else {
                bucket.deadline = bucket.entries.iter().map(|entry| entry.2).min().unwrap();
                if bucket.deadline != old_deadline && self.deadline == Some(old_deadline) {
                    self.deadline_dirty = true;
                }
            }
        }
        before - self.count
    }
    pub(super) fn take_pid_with_deadlines(&mut self, pid: i32) -> Vec<(T, Instant)> {
        let Some(bucket) = self.buckets.remove(&pid) else {
            return Vec::new();
        };
        self.order.retain(|entry| *entry != pid);
        self.count -= bucket.entries.len();
        self.bytes -= bucket.bytes;
        if self.deadline == Some(bucket.deadline) {
            self.deadline_dirty = true;
        }
        bucket
            .entries
            .into_iter()
            .map(|(packet, _, deadline)| (packet, deadline))
            .collect()
    }
    pub(super) fn next_pid(&self) -> Option<i32> {
        self.order.front().copied()
    }
    pub(super) fn next_deadline(&mut self) -> Option<Instant> {
        if self.deadline_dirty {
            self.deadline = self.buckets.values().map(|bucket| bucket.deadline).min();
            self.deadline_dirty = false;
        }
        self.deadline
    }
    pub(super) fn bucket_count(&self) -> usize {
        self.buckets.len()
    }
    pub(super) fn packet_total(&self) -> usize {
        self.count
    }
    pub(super) fn contains_pid(&self, pid: i32) -> bool {
        self.buckets.contains_key(&pid)
    }
    pub(super) fn packet_count(&self, pid: i32) -> usize {
        self.buckets
            .get(&pid)
            .map_or(0, |bucket| bucket.entries.len())
    }
    pub(super) fn rotate_pid(&mut self, pid: i32) {
        if self.order.front() == Some(&pid) {
            self.order.pop_front();
            self.order.push_back(pid);
        }
    }
    pub(super) fn new() -> Self {
        Self {
            buckets: HashMap::new(),
            order: VecDeque::new(),
            count: 0,
            bytes: index_reservation::<T>(),
            deadline: None,
            deadline_dirty: false,
        }
    }
    pub(super) fn push(&mut self, pid: i32, packet: T, bytes: usize, deadline: Instant) -> bool {
        if pid <= 0 || self.count >= 4096 {
            return false;
        }
        let bucket = self.buckets.get(&pid);
        let count = bucket.map_or(0, |bucket| bucket.entries.len());
        let mut new_bucket = None;
        let pid_bytes = match bucket {
            Some(bucket) => bucket.bytes,
            None => {
                let Some(minimum) = 64usize
                    .checked_mul(std::mem::size_of::<(T, usize, Instant)>())
                    .and_then(|v| v.checked_add(256))
                else {
                    return false;
                };
                if minimum.checked_add(bytes).is_none_or(|v| v > 256 * 1024)
                    || self
                        .bytes
                        .checked_add(minimum)
                        .and_then(|v| v.checked_add(bytes))
                        .is_none_or(|v| v > 8 * 1024 * 1024)
                {
                    return false;
                }
                let entries = VecDeque::with_capacity(64);
                let Some(reserved) = entries
                    .capacity()
                    .checked_mul(std::mem::size_of::<(T, usize, Instant)>())
                    .and_then(|v| v.checked_add(256))
                else {
                    return false;
                };
                new_bucket = Some(Bucket {
                    entries,
                    bytes: reserved,
                    deadline,
                });
                reserved
            }
        };
        let added = bytes.saturating_add(if new_bucket.is_some() { pid_bytes } else { 0 });
        if pid <= 0
            || count >= 64
            || self.count >= 4096
            || pid_bytes.checked_add(bytes).is_none_or(|v| v > 256 * 1024)
            || self
                .bytes
                .checked_add(added)
                .is_none_or(|v| v > 8 * 1024 * 1024)
        {
            return false;
        }
        let bucket = self.buckets.entry(pid).or_insert_with(|| {
            self.order.push_back(pid);
            new_bucket.unwrap()
        });
        bucket.entries.push_back((packet, bytes, deadline));
        bucket.bytes += bytes;
        bucket.deadline = bucket.deadline.min(deadline);
        self.count += 1;
        self.bytes += added;
        if !self.deadline_dirty {
            self.deadline = Some(self.deadline.map_or(deadline, |old| old.min(deadline)));
        }
        true
    }
    #[cfg(test)]
    fn take_pid(&mut self, pid: i32, now: Instant) -> Vec<T> {
        self.take_pid_with_deadlines(pid)
            .into_iter()
            .filter_map(|(packet, deadline)| (now < deadline).then_some(packet))
            .collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    #[test]
    fn known_arrival_drains_unexpired_older_packets_in_order() {
        let now = Instant::now();
        let mut pending = Pending::new();
        assert!(pending.push(17, 'a', 1, now + Duration::from_millis(200)));
        assert!(pending.push(18, 'x', 1, now + Duration::from_millis(200)));
        assert!(pending.push(17, 'b', 1, now + Duration::from_millis(200)));
        assert_eq!(pending.take_pid(17, now), vec!['a', 'b']);
        assert_eq!(pending.take_pid(18, now), vec!['x']);
    }

    #[test]
    fn limits_and_expiration_prevent_unbounded_retention() {
        let now = Instant::now();
        let mut pending = Pending::new();
        for _ in 0..64 {
            assert!(pending.push(17, 1, 1, now + Duration::from_millis(200)));
        }
        assert!(!pending.push(17, 2, 1, now + Duration::from_millis(200)));
        assert!(
            pending
                .take_pid(17, now + Duration::from_millis(200))
                .is_empty()
        );
        let reservation = 64 * std::mem::size_of::<(i32, usize, Instant)>() + 256;
        assert!(pending.push(
            17,
            3,
            256 * 1024 - reservation,
            now + Duration::from_millis(201)
        ));
        assert!(!pending.push(17, 4, 1, now + Duration::from_millis(201)));
        assert!(!pending.push(0, 5, 1, now + Duration::from_millis(201)));
    }

    #[test]
    fn global_limits_are_shared_between_processes_and_released_after_drain() {
        let now = Instant::now();
        let mut pending = Pending::new();
        let mut pid = 1;
        while pending.push(pid, pid, 200 * 1024, now + Duration::from_secs(1)) {
            pid += 1;
        }
        assert!(pid > 1 && pid < 100);
        assert_eq!(pending.take_pid(1, now), vec![1]);
        assert!(pending.push(pid, pid, 200 * 1024, now + Duration::from_secs(1)));

        let mut pending = Pending::new();
        for pid in 1..=64 {
            for _ in 0..64 {
                assert!(pending.push(pid, pid, 1, now + Duration::from_secs(1)));
            }
        }
        assert!(!pending.push(65, 65, 1, now + Duration::from_secs(1)));
    }

    #[test]
    fn rotation_allows_other_pids_to_progress_without_reordering_a_pid() {
        let now = Instant::now();
        let mut pending = Pending::new();
        pending.push(1, 'a', 1, now + Duration::from_secs(2));
        pending.push(2, 'x', 1, now + Duration::from_secs(1));
        pending.push(1, 'b', 1, now + Duration::from_secs(2));
        assert_eq!(pending.next_pid(), Some(1));
        pending.rotate_pid(1);
        assert_eq!(pending.next_pid(), Some(2));
        assert_eq!(pending.next_deadline(), Some(now + Duration::from_secs(1)));
        assert_eq!(pending.take_pid(1, now), vec!['a', 'b']);
    }

    #[test]
    fn draining_retains_individual_deadlines_for_the_final_send_check() {
        let now = Instant::now();
        let mut pending = Pending::new();
        let deadline = now + Duration::from_millis(200);
        pending.push(1, 'a', 1, deadline);
        assert_eq!(pending.take_pid_with_deadlines(1), vec![('a', deadline)]);
    }

    #[test]
    fn expired_head_does_not_remove_later_unexpired_packet() {
        let now = Instant::now();
        let mut pending = Pending::new();
        pending.push(1, 'a', 1, now + Duration::from_millis(100));
        pending.push(1, 'b', 1, now + Duration::from_millis(200));
        pending.expire_pid(1, now + Duration::from_millis(100));
        assert_eq!(
            pending.next_deadline(),
            Some(now + Duration::from_millis(200))
        );
        assert_eq!(
            pending.take_pid(1, now + Duration::from_millis(100)),
            vec!['b']
        );
    }

    #[test]
    fn expired_entries_do_not_release_charge_for_retained_bucket_capacity() {
        let now = Instant::now();
        let mut pending = Pending::new();
        for _ in 0..63 {
            assert!(pending.push(1, 0u8, 1, now));
        }
        assert!(pending.push(1, 0u8, 1, now + Duration::from_secs(1)));
        pending.expire_pid(1, now);
        let bucket = pending.buckets.get(&1).unwrap();
        assert!(
            bucket.bytes >= bucket.entries.capacity() * std::mem::size_of::<(u8, usize, Instant)>()
        );
        assert!(pending.bytes >= bucket.bytes);
    }

    #[test]
    fn deadline_is_recomputed_after_earliest_bucket_is_removed() {
        let now = Instant::now();
        let mut pending = Pending::new();
        pending.push(1, 'a', 1, now + Duration::from_secs(1));
        pending.push(2, 'b', 1, now + Duration::from_secs(2));
        assert_eq!(pending.next_deadline(), Some(now + Duration::from_secs(1)));
        pending.take_pid(1, now);
        assert_eq!(pending.next_deadline(), Some(now + Duration::from_secs(2)));
    }

    #[test]
    fn observed_250ms_monitor_lag_does_not_expire_pending_packet() {
        let start = Instant::now();
        let mut pending = Pending::new();
        assert!(pending.push(1, 'a', 1, start + super::super::tun::PENDING_TIMEOUT));
        assert_eq!(
            pending.take_pid(1, start + Duration::from_millis(250)),
            vec!['a']
        );
    }

    #[test]
    fn scanning_unexpired_bucket_keeps_cached_deadline_valid() {
        let now = Instant::now();
        let mut pending = Pending::new();
        pending.push(1, 'a', 1, now + Duration::from_secs(1));
        pending.next_deadline();
        pending.expire_pid(1, now);
        assert!(!pending.deadline_dirty);
    }
}
