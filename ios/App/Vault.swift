import Foundation
import CryptoKit
import Security

struct CampusVault {
    private let root: URL
    private var dataURL: URL { root.appendingPathComponent("timetable.gcm") }
    private var backupURL: URL { root.appendingPathComponent("previous.gcm") }
    private var markURL: URL { root.appendingPathComponent("last-attempt") }
    var hasBackup: Bool { FileManager.default.fileExists(atPath: backupURL.path) }

    init() {
        root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Campus", isDirectory: true)
    }

    #if DEBUG && targetEnvironment(simulator)
    init(testRoot: URL) { root = testRoot }
    #endif

    private func prepare() throws {
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        var directory = root
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try directory.setResourceValues(values)
    }

    private func key(_ name: String, create: Bool) throws -> SymmetricKey {
        let service = (Bundle.main.bundleIdentifier ?? "ZoneNaN") + ".campus"
        let attrs: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: name
        ]
        var query = attrs
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var value: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &value)
        if status == errSecSuccess, let bytes = value as? Data, bytes.count == 32 {
            return SymmetricKey(data: bytes)
        }
        guard status == errSecItemNotFound, create else { throw CampusError.storage }
        let fresh = SymmetricKey(size: .bits256)
        var item = attrs
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        item[kSecValueData as String] = fresh.withUnsafeBytes { Data($0) }
        let result = SecItemAdd(item as CFDictionary, nil)
        if result == errSecDuplicateItem { return try key(name, create: false) }
        guard result == errSecSuccess else { throw CampusError.storage }
        return fresh
    }

    func tag(for number: String) throws -> String {
        guard (6...20).contains(number.utf8.count), number.utf8.allSatisfy({ (48...57).contains($0) }),
              number.contains(where: { $0 != "0" }) else { throw CampusError.mismatch }
        let digest = HMAC<SHA256>.authenticationCode(for: Data(number.utf8), using: try key("owner.v1", create: true))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    private func decode(_ data: Data) throws -> Schedule {
        guard data.count <= 6_000_000 else { throw CampusError.storage }
        let box = try AES.GCM.SealedBox(combined: data)
        let clear = try AES.GCM.open(box, using: key("schedule.v1", create: false))
        let plan = try JSONDecoder().decode(Schedule.self, from: clear)
        guard plan.valid else { throw CampusError.storage }
        return plan
    }

    func load() throws -> Schedule {
        if !FileManager.default.fileExists(atPath: dataURL.path) { return Schedule() }
        return try decode(Data(contentsOf: dataURL))
    }

    func save(_ plan: Schedule, checkpoint: Bool = true) throws {
        guard plan.valid else { throw CampusError.invalid }
        try prepare()
        let encoded = try JSONEncoder().encode(plan)
        let sealed = try AES.GCM.seal(encoded, using: key("schedule.v1", create: true))
        guard let blob = sealed.combined, try decode(blob) == plan else { throw CampusError.storage }
        if checkpoint, FileManager.default.fileExists(atPath: dataURL.path) {
            let previous = try Data(contentsOf: dataURL)
            let old = try decode(previous)
            if old.school != plan.school || old.personal != plan.personal || old.stopped != plan.stopped {
                try previous.write(to: backupURL, options: [.atomic, .completeFileProtection])
            }
        }
        try blob.write(to: dataURL, options: [.atomic, .completeFileProtection])
    }

    func restore() throws -> Schedule {
        let previous = try decode(Data(contentsOf: backupURL))
        try save(previous, checkpoint: false)
        try? FileManager.default.removeItem(at: backupURL)
        return previous
    }

    func eraseCalendar() throws {
        for file in [backupURL, dataURL] where FileManager.default.fileExists(atPath: file.path) {
            try FileManager.default.removeItem(at: file)
        }
    }

    // This day marker survives sign-out, so another session cannot cause a duplicate.
    func lastAttempt() throws -> String {
        if !FileManager.default.fileExists(atPath: markURL.path) { return "" }
        let value = try String(contentsOf: markURL, encoding: .utf8)
        guard Campus.dateID(value) != nil else { throw CampusError.storage }
        return value
    }

    func claim(_ day: String) throws -> Bool {
        guard day == Campus.iso(Date()), try lastAttempt() != day else { return false }
        try prepare()
        try Data(day.utf8).write(to: markURL, options: [.atomic, .completeFileProtection])
        return try lastAttempt() == day
    }
}
