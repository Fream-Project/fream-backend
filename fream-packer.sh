#!/bin/bash

# FREAM PACKER SCRIPT: Creates, unpacks & validate game chunks from Folder or Zip
# Also used by the server (packed into its jar). Exit code 0 only on success; errors go to stderr.

set -o pipefail

COMMAND=$1
INPUT=$2
OUTPUT=$3
CHUNK_SIZE=${4:-50M}

RAW_TMP="${FREAM_TMPDIR:-${TMPDIR:-/tmp}}"
mkdir -p "$RAW_TMP"
TMP_BASE=$(cd -- "$RAW_TMP" && pwd)

fail() {
    echo "ERROR: $*" >&2
    exit 1
}

show_help() {
    echo "FREAM Packer:"
    echo "  ./fream-packer.sh pack <input_folder> <output_folder> [chunk_size]"
    echo "  ./fream-packer.sh pack-zip <input.zip> <output_folder> [chunk_size]"
    echo "  ./fream-packer.sh unpack <input_folder_with_chunks> <output_folder>"
    echo "  ./fream-packer.sh check <input_folder_with_chunks>"
    echo ""
    echo "Custom Temp Directory:"
    echo "  FREAM_TMPDIR=/path/to/custom_tmp ./fream-packer.sh pack-zip ..."
    echo ""
    echo "Example: ./fream-packer.sh pack ./DOOM ./chunks 50M"
}

if [ -z "$COMMAND" ] || [ -z "$INPUT" ]; then
    show_help
    exit 1
fi

parse_size() {
    if [[ $1 =~ ^([0-9]+)M$ ]]; then echo $((BASH_REMATCH[1] * 1024 * 1024))
    elif [[ $1 =~ ^([0-9]+)G$ ]]; then echo $((BASH_REMATCH[1] * 1024 * 1024 * 1024))
    else echo "$1"; fi
}

unwrap_folder() {
    local DIR=$1
    shopt -s dotglob nullglob
    while true; do
        local items=()
        for item in "$DIR"/*; do
            local base
            base=$(basename "$item")
            if [ "$base" != "__MACOSX" ] && [ "$base" != ".DS_Store" ]; then
                items+=("$item")
            fi
        done

        if [ ${#items[@]} -eq 1 ] && [ -d "${items[0]}" ]; then
            echo "--> Single top-level wrapper directory detected: '$(basename "${items[0]}")'. Stripping it..." >&2
            DIR="${items[0]}"
        else
            break
        fi
    done
    shopt -u dotglob nullglob
    echo "$DIR"
}

pack_folder() {
    local RAW_IN_DIR=$1
    local OUT_DIR=$2
    local SIZE_LIMIT
    SIZE_LIMIT=$(parse_size "$CHUNK_SIZE")

    local IN_DIR
    IN_DIR=$(unwrap_folder "$RAW_IN_DIR")

    mkdir -p "$OUT_DIR"
    OUT_DIR=$(cd -- "$OUT_DIR" && pwd)

    echo "Packing folder '$IN_DIR' into independent ~$CHUNK_SIZE chunks at '$OUT_DIR'..."
    echo "Using temp directory base: '$TMP_BASE'"

    cd -- "$IN_DIR" || fail "Input folder '$IN_DIR' not found"

    local CHUNK_IDX=1
    local CURRENT_SIZE=0
    local TMP_LIST
    TMP_LIST=$(mktemp -p "$TMP_BASE")

    create_chunk() {
        if [ -s "$TMP_LIST" ]; then
            local CHUNK_NAME
            CHUNK_NAME=$(printf "chunk_%04d.tar.gz" "$CHUNK_IDX")
            echo " Creating $CHUNK_NAME ($((CURRENT_SIZE / 1024 / 1024)) MB)"

            tar -czf "$OUT_DIR/$CHUNK_NAME" -T "$TMP_LIST" || fail "Could not create $CHUNK_NAME"

            CHUNK_IDX=$((CHUNK_IDX + 1))
            : > "$TMP_LIST"
            CURRENT_SIZE=0
        fi
    }

    find . -type d -empty -print > "$TMP_LIST"

    while IFS= read -r -d '' FILE; do
        local FILE_CLEAN="${FILE#./}"

        local SIZE
        SIZE=$(wc -c < "$FILE_CLEAN" | awk '{print $1}')

        if [ "$SIZE" -ge "$SIZE_LIMIT" ]; then
            local CHUNK_NAME
            CHUNK_NAME=$(printf "chunk_%04d.tar.gz" "$CHUNK_IDX")
            echo " Creating multi-part archive for big file: $CHUNK_NAME ($((SIZE / 1024 / 1024)) MB)"

            local SINGLE_TMP
            SINGLE_TMP=$(mktemp -p "$TMP_BASE")
            echo "$FILE_CLEAN" > "$SINGLE_TMP"

            tar -czf - -T "$SINGLE_TMP" | split -b "$SIZE_LIMIT" -d -a 3 - "$OUT_DIR/${CHUNK_NAME}.part" \
                || fail "Could not create $CHUNK_NAME"

            rm -f "$SINGLE_TMP"
            CHUNK_IDX=$((CHUNK_IDX + 1))
        else
            echo "$FILE_CLEAN" >> "$TMP_LIST"
            CURRENT_SIZE=$((CURRENT_SIZE + SIZE))

            if [ "$CURRENT_SIZE" -ge "$SIZE_LIMIT" ]; then
                create_chunk
            fi
        fi
    done < <(find . -type f -print0)

    create_chunk
    rm -f "$TMP_LIST"

    echo "Generating SHA256 manifest..."
    cd -- "$OUT_DIR" || fail "Output folder not found"
    shopt -s nullglob
    local CHUNKS=(chunk_*.tar.gz chunk_*.tar.gz.part*)
    shopt -u nullglob
    [ ${#CHUNKS[@]} -gt 0 ] || fail "Nothing to pack in '$RAW_IN_DIR'"
    sha256sum "${CHUNKS[@]}" > manifest.sha256 || fail "Could not write the manifest"
    echo "Done."
}

case $COMMAND in
    pack)
        if [ -z "$OUTPUT" ]; then show_help; exit 1; fi
        pack_folder "$INPUT" "$OUTPUT"
        ;;

    pack-zip)
        if [ -z "$OUTPUT" ]; then show_help; exit 1; fi

        TEMP_DIR=$(mktemp -d -p "$TMP_BASE")
        echo "Extracting ZIP '$INPUT' to temporary directory $TEMP_DIR..."
        unzip -q "$INPUT" -d "$TEMP_DIR" || fail "Could not extract '$INPUT'"

        pack_folder "$TEMP_DIR" "$OUTPUT"

        echo "Cleaning up temporary files..."
        rm -rf "$TEMP_DIR"
        echo "Done!"
        ;;

    unpack)
        if [ -z "$OUTPUT" ]; then show_help; exit 1; fi
        mkdir -p "$OUTPUT"

        echo "Extracting chunks from '$INPUT' to '$OUTPUT'..."

        for CHUNK in "$INPUT"/chunk_*.tar.gz; do
            if [ -f "$CHUNK" ]; then
                echo " Extracting $(basename "$CHUNK")...."
                tar -xzf "$CHUNK" -C "$OUTPUT" || fail "Could not extract $(basename "$CHUNK")"
            fi
        done

        for PART_ZERO in "$INPUT"/chunk_*.tar.gz.part000; do
            if [ -f "$PART_ZERO" ]; then
                BASE="${PART_ZERO%.part000}"
                echo " Reassembling and extracting $(basename "$BASE")..."
                cat "${BASE}.part"* | tar -xzf - -C "$OUTPUT" || fail "Could not extract $(basename "$BASE")"
            fi
        done

        echo "Extraction successful"
        ;;

    check)
        echo "Checking chunk integrity in '$INPUT'..."
        [ -f "$INPUT/manifest.sha256" ] || fail "manifest.sha256 not found!"

        cd -- "$INPUT" || fail "Path not found"

        if sha256sum -c manifest.sha256; then
            echo "All chunks are valid!"

            echo "Testing individual archive structures..."
            CORRUPTED=0

            for CHUNK in chunk_*.tar.gz; do
                if [ -f "$CHUNK" ]; then
                    if ! tar -tzf "$CHUNK" > /dev/null 2>&1; then
                        echo " ERROR: Archive structure corrupted in $CHUNK!"
                        CORRUPTED=1
                    fi
                fi
            done

            for PART_ZERO in chunk_*.tar.gz.part000; do
                if [ -f "$PART_ZERO" ]; then
                    BASE="${PART_ZERO%.part000}"
                    if ! cat "${BASE}.part"* | tar -tzf - > /dev/null 2>&1; then
                        echo " ERROR: Reassembled archive structure corrupted in ${BASE}!"
                        CORRUPTED=1
                    fi
                fi
            done

            [ "$CORRUPTED" -eq 0 ] || fail "Archive structure corrupted"
            echo "Archive structures are valid!"
        else
            fail "Chunk data is corrupted!"
        fi
        ;;

    *)
        show_help
        exit 1
        ;;
esac