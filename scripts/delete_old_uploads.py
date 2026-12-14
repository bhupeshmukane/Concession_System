import os
import time

# ==========================================
# Configuration
# ==========================================

UPLOADS_FOLDER = r"C:\RCS\rcs\uploads"

FOLDERS = [
    "aadhar-cards",
    "caste-certificates",
    "other-documents"
]

DELETE_AFTER_DAYS = 45

# ==========================================

DELETE_AFTER_SECONDS = DELETE_AFTER_DAYS * 24 * 60 * 60
current_time = time.time()

deleted_count = 0

print("=" * 60)
print("RCS Upload Cleanup Started")
print("=" * 60)

for folder in FOLDERS:

    folder_path = os.path.join(UPLOADS_FOLDER, folder)

    if not os.path.exists(folder_path):
        print(f"Folder not found: {folder_path}")
        continue

    print(f"\nChecking folder: {folder}")

    for filename in os.listdir(folder_path):

        file_path = os.path.join(folder_path, filename)

        if not os.path.isfile(file_path):
            continue

        try:
            # Last modified time
            file_time = os.path.getmtime(file_path)

            # Age in days
            age_days = (current_time - file_time) / (24 * 60 * 60)

            # Delete if older than limit
            if age_days >= DELETE_AFTER_DAYS:
                os.remove(file_path)
                deleted_count += 1
                print(f"Deleted: {filename} ({age_days:.1f} days old)")

        except Exception as e:
            print(f"Could not delete: {filename}")
            print(f"Reason: {e}")

print("\n" + "=" * 60)
print(f"Cleanup Finished")
print(f"Total Files Deleted : {deleted_count}")
print("=" * 60)