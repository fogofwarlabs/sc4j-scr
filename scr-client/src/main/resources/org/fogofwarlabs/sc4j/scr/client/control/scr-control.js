// The prelude of ScrControlApi. It converts the byte arrays of the object memory, which scr-control.d.ts declares: the host functions return and
// accept bytes as Base64 and accept a pattern only as an array.
(function () {
    'use strict';

    const {readBytes, find, writeBytes} = memory;

    // A Uint8Array converts other numbers without an error, so the values of any other array are checked first.
    function toBytes(values) {
        if (values instanceof Uint8Array) {
            return values;
        }

        const array = Array.from(values);

        if (!array.every(value => Number.isInteger(value) && value >= 0 && value <= 255)) {
            throw new RangeError("'bytes' must hold integers from 0 to 255.");
        }

        return Uint8Array.from(array);
    }

    Object.assign(memory, {
        readBytes: (address, length) => Uint8Array.fromBase64(readBytes(address, length)),
        find: (pattern, from, to) => find(Array.from(pattern), from, to),
        writeBytes: (address, bytes) => writeBytes(address, toBytes(bytes).toBase64())
    });
})();
