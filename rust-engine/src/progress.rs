use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

/// Lock-free atomic progress counters polled by Kotlin UI every 100ms.
/// Zero JNI callbacks are ever invoked inside hot extraction/compression loops.
pub struct ProgressState {
    pub bytes_processed: AtomicU64,
    pub bytes_total: AtomicU64,
    pub files_processed: AtomicU64,
    pub files_total: AtomicU64,
    /// 0 = Idle, 1 = Running, 2 = Completed, 3 = Cancelled, 4 = Error
    pub status: AtomicU64,
    pub cancelled: AtomicBool,
}

impl ProgressState {
    pub const fn new() -> Self {
        Self {
            bytes_processed: AtomicU64::new(0),
            bytes_total: AtomicU64::new(0),
            files_processed: AtomicU64::new(0),
            files_total: AtomicU64::new(0),
            status: AtomicU64::new(0),
            cancelled: AtomicBool::new(false),
        }
    }

    pub fn reset(&self, total_bytes: u64, total_files: u64) {
        self.bytes_processed.store(0, Ordering::Release);
        self.bytes_total.store(total_bytes, Ordering::Release);
        self.files_processed.store(0, Ordering::Release);
        self.files_total.store(total_files, Ordering::Release);
        self.cancelled.store(false, Ordering::Release);
        self.status.store(1, Ordering::Release);
    }

    pub fn add_bytes(&self, delta: u64) {
        self.bytes_processed.fetch_add(delta, Ordering::Relaxed);
    }

    pub fn inc_file(&self) {
        self.files_processed.fetch_add(1, Ordering::Relaxed);
    }

    pub fn is_cancelled(&self) -> bool {
        self.cancelled.load(Ordering::Acquire)
    }

    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::Release);
        self.status.store(3, Ordering::Release);
    }

    pub fn finish(&self, ok: bool) {
        let code = if self.is_cancelled() {
            3
        } else if ok {
            2
        } else {
            4
        };
        self.status.store(code, Ordering::Release);
    }

    pub fn snapshot(&self) -> [i64; 5] {
        [
            self.bytes_processed.load(Ordering::Acquire) as i64,
            self.bytes_total.load(Ordering::Acquire) as i64,
            self.files_processed.load(Ordering::Acquire) as i64,
            self.files_total.load(Ordering::Acquire) as i64,
            self.status.load(Ordering::Acquire) as i64,
        ]
    }
}

pub static GLOBAL_PROGRESS: ProgressState = ProgressState::new();
