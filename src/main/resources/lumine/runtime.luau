--!nolint BuiltinGlobalWrite
--!nolint FunctionUnused
--!nolint LocalShadow

--[[
    I don't recommend reading this file unless you need a true understanding of how the API is registered.
    This code is messy and is more like a frontfacing interface for the java codebase.
]]

local host, compile, phase = ...
local callbacks = {}
local modules = {}
local loading = {}
local function register(event, callback)
    assert(phase == "server", "Events are only available in server scripts")
    assert(type(callback) == "function", "Expected a callback")
    local listeners = callbacks[event]
    if not listeners then
        listeners = {}
        callbacks[event] = listeners
    end
    assert(#listeners < 256, "Listener limit reached")
    table.insert(listeners, callback)
end

function item(...)
    local args = table.pack(...)
    host("item", args)
end

function print(...)
    local args = table.pack(...)
    for i = 1, args.n do
        args[i] = tostring(args[i])
    end
    host("log", table.concat(args, "\t", 1, args.n))
end

function warn(...)
    local args = table.pack(...)
    for i = 1, args.n do
        args[i] = tostring(args[i])
    end
    host("warn", table.concat(args, "\t", 1, args.n))
end

function require(path)
    assert(type(path) == "string" and path:match("^@modules/[A-Za-z0-9_/%-]+$"), "Use require('@modules/Name')")
    if modules[path] ~= nil then
        return modules[path]
    end
    assert(not loading[path], "Circular require: " .. path)
    loading[path] = true
    local ok, result = pcall(function()
        local source = host("module.read", path)
        return compile("@" .. path, source)()
    end)
    loading[path] = nil
    if not ok then
        error(result, 2)
    end
    assert(result ~= nil, "Module must return a non-nil value")
    modules[path] = result
    return result
end

local function writeContentProperty(
    kind: string,
    id: string,
    path: string,
    value: any
)
    local valueType = type(value)

    if valueType == "table" then
        for key, entry in value do
            local childPath = if path == ""
                then tostring(key)
                else path .. "." .. tostring(key)

            writeContentProperty(
                kind,
                id,
                childPath,
                entry
            )
        end

        return
    end

    assert(
        valueType == "string"
            or valueType == "number"
            or valueType == "boolean",
        "Unsupported content property: " .. path
    )

    host(
        "content.property",
        kind,
        id,
        path,
        valueType,
        tostring(value)
    )
end

local function registerContent(kind: string)
    return function(id: string, options)
        assert(
            phase == "startup",
            "Content can only be registered in startup scripts"
        )

        assert(type(id) == "string", "Expected a content ID")

        options = options or {}

        assert(type(options) == "table", "Expected options")

        if not id:find(":", 1, true) then
            id = "lumine:" .. id
        end

        host("content.begin", kind, id)

        for key, value in options do
            writeContentProperty(
                kind,
                id,
                tostring(key),
                value
            )
        end

        host("content.finish", kind, id)

        return id
    end
end

Registry = table.freeze({
    item = registerContent("item"),
    block = registerContent("block"),
    fluid = registerContent("fluid"),
})

ServerEvents = table.freeze({
    loaded = function(callback) register("server.loaded", callback) end,
    tick = function(callback) register("server.tick", callback) end,
})
PlayerEvents = table.freeze({
    loggedIn = function(callback) register("player.loggedIn", callback) end,
    loggedOut = function(callback) register("player.loggedOut", callback) end,
})
BlockEvents = table.freeze({
    broken = function(callback) register("block.broken", callback) end,
})

local function decodeTagList(value: string): {string}
    local result = {}

    for entry in string.gmatch(value, "[^\n]+") do
        table.insert(result, entry)
    end

    return result
end

Tags = table.freeze({
    exists = function(tag: string): boolean
        return host("tags.exists", tag) == "true"
    end,

    getItems = function(tag: string): {string}
        return decodeTagList(
            host("tags.getItems", tag)
        )
    end,

    contains = function(tag: string, item: string): boolean
        return host("tags.contains", tag, item) == "true"
    end,

    getItemTags = function(item: string): {string}
        return decodeTagList(
            host("tags.getItemTags", item)
        )
    end,

    count = function(tag: string): number
        return tonumber(host("tags.count", tag)) or 0
    end,

    list = function(namespace: string?): {string}
        return decodeTagList(
            host("tags.list", namespace or "")
        )
    end,
})

local OrePrefixes = {
    { "block", "storage_blocks" },
    { "ingot", "ingots" },
    { "nugget", "nuggets" },
    { "ore", "ores" },
    { "dust", "dusts" },
    { "gem", "gems" },
    { "plate", "plates" },
    { "rod", "rods" },
    { "gear", "gears" },
    { "wire", "wires" },
    { "raw", "raw_materials" },
    { "sheet", "plates" },
    { "crystal", "crystals" },
    { "clump", "clumps" },
    { "shard", "shards" },
    { "dirtyDust", "dirty_dusts" },
}

local OreAliases = {
    logWood = "minecraft:logs",
    plankWood = "minecraft:planks",
    stickWood = "forge:rods/wooden",
    stone = "forge:stone",
    cobblestone = "forge:cobblestone",
    glass = "forge:glass",
    paneGlass = "forge:glass_panes",
    sand = "minecraft:sand",
    wool = "minecraft:wool",
}

local function toSnakeCase(value: string): string
    value = value:gsub("(%u)(%u%l)", "%1_%2")
    value = value:gsub("(%l)(%u)", "%1_%2")

    return string.lower(value)
end

local function resolveOreName(name: string): string
    name = name:gsub("^#", "")

    if string.find(name, ":", 1, true) then
        return name
    end

    local alias = OreAliases[name]

    if alias then
        return alias
    end

    for _, entry in OrePrefixes do
        local prefix = entry[1]
        local category = entry[2]

        if name:sub(1, #prefix) == prefix then
            local material = name:sub(#prefix + 1)

            if material ~= "" then
                return "forge:"
                    .. category
                    .. "/"
                    .. toSnakeCase(material)
            end
        end
    end

    error("Unknown ore dictionary name: " .. name, 2)
end

OreDictionary = table.freeze({
    resolve = resolveOreName,

    exists = function(name: string): boolean
        return Tags.exists(resolveOreName(name))
    end,

    getItems = function(name: string): {string}
        return Tags.getItems(resolveOreName(name))
    end,

    contains = function(name: string, item: string): boolean
        return Tags.contains(resolveOreName(name), item)
    end,

    count = function(name: string): number
        return Tags.count(resolveOreName(name))
    end,

    getFirst = function(name: string): string?
        return Tags.getItems(resolveOreName(name))[1]
    end,
})

local function createPlayer(fields)
    local token = fields.token
    return table.freeze({
        name = fields.playerName,
        uuid = fields.playerUuid,
        dimension = fields.dimension,
        sendMessage = function(_, message)
            assert(type(message) == "string", "Expected a message string")
            host("player.message", token, message)
        end,
        give = function(_, item, count)
            assert(type(item) == "string", "Expected an item ID")
            host("player.give", token, item, tostring(count or 1))
        end,
    })
end

local NBTTypes = setmetatable({}, { __mode = "k" })

local function TypedNBT(kind: string, value: any)
    local object = table.freeze({
        Value = value,
    })

    NBTTypes[object] = kind

    return object
end

local function QuoteSNBT(value: string): string
    return '"' .. value
        :gsub("\\", "\\\\")
        :gsub('"', '\\"') .. '"'
end

local function SerializeNBT(value: any): string
    local Visited = {}

    local function Encode(input: any, depth: number): string
        assert(depth <= 32, "NBT nesting limit exceeded")

        local valueType = type(input)

        if valueType == "string" then
            return QuoteSNBT(input)
        elseif valueType == "boolean" then
            return if input then "1b" else "0b"
        elseif valueType == "number" then
            assert(
                input == input and math.abs(input) < math.huge,
                "NBT numbers must be finite"
            )

            if input % 1 == 0 then
                assert(
                    input >= -2147483648 and input <= 2147483647,
                    "Use NBT.Long for large integers"
                )

                return string.format("%.0f", input)
            end

            return tostring(input) .. "d"
        elseif valueType ~= "table" then
            error("Unsupported NBT type: " .. valueType)
        end

        local nbtType = NBTTypes[input]

        if nbtType then
            local raw = input.Value

            if nbtType == "byte_array"
                or nbtType == "int_array"
                or nbtType == "long_array"
            then
                local prefix = if nbtType == "byte_array"
                    then "B"
                    elseif nbtType == "int_array"
                    then "I"
                    else "L"

                local suffix = if prefix == "B"
                    then "b"
                    elseif prefix == "L"
                    then "L"
                    else ""

                local parts = {}

                for index, element in ipairs(raw) do
                    assert(
                        type(element) == "number"
                            and element % 1 == 0,
                        "NBT array elements must be integers"
                    )

                    parts[index] =
                        string.format("%.0f", element) .. suffix
                end

                return "[" .. prefix .. ";"
                    .. table.concat(parts, ",") .. "]"
            end

            if nbtType == "list" then
                assert(not Visited[input], "Circular NBT table")
                Visited[input] = true

                local parts = {}

                for index, element in ipairs(raw) do
                    parts[index] = Encode(element, depth + 1)
                end

                Visited[input] = nil

                return "[" .. table.concat(parts, ",") .. "]"
            end

            local suffixes = {
                byte = "b",
                short = "s",
                int = "",
                long = "L",
                float = "f",
                double = "d",
            }

            local suffix = suffixes[nbtType]

            assert(suffix ~= nil, "Unknown NBT type")

            local number = if nbtType == "float"
                or nbtType == "double"
                then tostring(raw)
                else string.format("%.0f", raw)

            return number .. suffix
        end

        assert(not Visited[input], "Circular NBT table")
        Visited[input] = true

        local count = 0
        local isArray = true
        local maxIndex = 0

        for key in pairs(input) do
            count += 1

            if type(key) ~= "number"
                or key < 1
                or key % 1 ~= 0
            then
                isArray = false
            else
                maxIndex = math.max(maxIndex, key)
            end
        end

        local parts = {}
        local result

        if isArray and count > 0 and maxIndex == count then
            for index = 1, count do
                parts[index] = Encode(
                    input[index],
                    depth + 1
                )
            end

            result = "[" .. table.concat(parts, ",") .. "]"
        else
            local keys = {}

            for key in pairs(input) do
                assert(
                    type(key) == "string",
                    "NBT compounds require string keys"
                )

                table.insert(keys, key)
            end

            table.sort(keys)

            for _, key in ipairs(keys) do
                table.insert(
                    parts,
                    QuoteSNBT(key)
                        .. ":"
                        .. Encode(input[key], depth + 1)
                )
            end

            result = "{" .. table.concat(parts, ",") .. "}"
        end

        Visited[input] = nil

        return result
    end

    return Encode(value, 0)
end

local function CheckInteger(value, minimum, maximum)
    assert(
        type(value) == "number"
            and value % 1 == 0
            and value >= minimum
            and value <= maximum,
        "Invalid NBT integer"
    )

    return value
end

local function CheckDecimal(value)
    assert(
        type(value) == "number"
            and value == value
            and math.abs(value :: number) < math.huge,
        "Invalid NBT number"
    )

    return value
end

NBT = table.freeze({
    Byte = function(value: number)
        return TypedNBT(
            "byte",
            CheckInteger(value, -128, 127)
        )
    end,

    Short = function(value: number)
        return TypedNBT(
            "short",
            CheckInteger(value, -32768, 32767)
        )
    end,

    Int = function(value: number)
        return TypedNBT(
            "int",
            CheckInteger(value, -2147483648, 2147483647)
        )
    end,

    Long = function(value: number)
        return TypedNBT(
            "long",
            CheckInteger(
                value,
                -9007199254740991,
                9007199254740991
            )
        )
    end,

    Float = function(value: number)
        return TypedNBT("float", CheckDecimal(value))
    end,

    Double = function(value: number)
        return TypedNBT("double", CheckDecimal(value))
    end,

    List = function(value: {any})
        return TypedNBT("list", value)
    end,

    ByteArray = function(value: {number})
        return TypedNBT("byte_array", value)
    end,

    IntArray = function(value: {number})
        return TypedNBT("int_array", value)
    end,

    LongArray = function(value: {number})
        return TypedNBT("long_array", value)
    end,

    Serialize = SerializeNBT,
})

local ItemCallbacks = {}

local function matchesItem(
    selector: string,
    itemId: string
): boolean
    if selector == "*" then
        return true
    end

    if selector:sub(1, 1) == "#" then
        return Tags.contains(selector, itemId)
    end

    if selector:sub(-2) == ":*" then
        return itemId:sub(1, #selector - 1)
            == selector:sub(1, -2)
    end

    if not selector:find(":", 1, true) then
        selector = "minecraft:" .. selector
    end

    return selector == itemId
end

local function matchesSelector(
    selector: string | {string},
    itemId: string
): boolean
    if type(selector) == "string" then
        return matchesItem(selector, itemId)
    end

    for _, entry in selector do
        if matchesItem(entry, itemId) then
            return true
        end
    end

    return false
end

local function registerItemEvent(name: string)
    return function(selector, callback)
        assert(
            phase == "server",
            "ItemEvents must be registered in server scripts"
        )

        if type(selector) == "function" then
            callback = selector
            selector = "*"
        end

        assert(
            type(selector) == "string"
                or type(selector) == "table",
            "Invalid item selector"
        )

        assert(
            type(callback) == "function",
            "Expected an item event callback"
        )

        if type(selector) == "table" then
            selector = table.freeze(table.clone(selector))
        end

        local callbacks = ItemCallbacks[name]

        if not callbacks then
            callbacks = {}
            ItemCallbacks[name] = callbacks
        end

        table.insert(callbacks, {
            selector = selector,
            callback = callback,
        })
    end
end

ItemEvents = table.freeze({
    rightClicked = registerItemEvent("item.rightClicked"),
    usedOnBlock = registerItemEvent("item.usedOnBlock"),
    usedOnEntity = registerItemEvent("item.usedOnEntity"),

    crafted = registerItemEvent("item.crafted"),
    smelted = registerItemEvent("item.smelted"),

    pickedUp = registerItemEvent("item.pickedUp"),
    dropped = registerItemEvent("item.dropped"),

    consumed = registerItemEvent("item.consumed"),
    destroyed = registerItemEvent("item.destroyed"),
})

local function toSNBT(value): string
    if value == nil then
        return ""
    end

    assert(
        type(value) == "string",
        "Expected an SNBT string"
    )

    return value
end

local function escapeJson(value: string): string
    value = value:gsub('\\', '\\\\')
    value = value:gsub('"', '\\"')
    value = value:gsub("[%z\1-\31]", function(char)
        return string.format("\\u%04x", string.byte(char))
    end)

    return '"' .. value .. '"'
end

local ItemMethods = {}

local ItemMeta = {}

local function serializeItem(item): string
    return string.format(
        '{"id":%s,"count":%d,"nbt":%s}',
        escapeJson(item.id),
        item.count,
        escapeJson(item.nbt)
    )
end

local ItemAPI = {}

function ItemAPI.of(id: string, count: number?, nbt: any?)
    assert(type(id) == "string", "Expected an item ID")

    count = if count == nil then 1 else count

    assert(
        type(count) == "number"
            and count >= 0
            and count <= 2147483647
            and count % 1 == 0,
        "Invalid item count"
    )

    if not id:find(":", 1, true) then
        id = "lumine:" .. id
    end

    assert(
        host("item.exists", id) == "true",
        "Unknown item: " .. id
    )

    return setmetatable({
        id = id,
        count = count,
        nbt = toSNBT(nbt),
    }, ItemMeta)
end

function ItemAPI.exists(id: string): boolean
    return host("item.exists", id) == "true"
end

function ItemAPI.empty()
    return ItemAPI.of("minecraft:air", 0)
end

function ItemMethods:serialize(): string
    return serializeItem(self)
end

function ItemMethods:info(): string
    return host("item.info", serializeItem(self))
end

function ItemMethods:copy()
    return ItemAPI.of(
        self.id,
        self.count,
        self.nbt
    )
end

function ItemMethods:setCount(count: number)
    assert(
        type(count) == "number"
            and count >= 0
            and count <= 2147483647
            and count % 1 == 0,
        "Invalid item count"
    )

    self.count = count

    return self
end

function ItemMethods:withCount(count: number)
    return self:copy():setCount(count)
end

function ItemMethods:setNbt(nbt: any)
    self.nbt = toSNBT(nbt)

    return self
end

function ItemMethods:withNbt(nbt: any)
    return self:copy():setNbt(nbt)
end

function ItemMethods:hasNbt(): boolean
    return self.nbt ~= "" and self.nbt ~= "{}"
end

function ItemMethods:containsNbt(nbt: any): boolean
    return host(
        "item.containsNbt",
        serializeItem(self),
        toSNBT(nbt)
    ) == "true"
end

function ItemMethods:hasTag(tag: string): boolean
    return host(
        "item.hasTag",
        serializeItem(self),
        tag
    ) == "true"
end

function ItemMethods:isEmpty(): boolean
    return self.id == "minecraft:air" or self.count == 0
end

function ItemMethods:matches(other): boolean
    return host(
        "item.matches",
        serializeItem(self),
        serializeItem(other)
    ) == "true"
end

function ItemMethods:strictMatches(other): boolean
    return host(
        "item.strictMatches",
        serializeItem(self),
        serializeItem(other)
    ) == "true"
end

ItemMeta.__index = ItemMethods

ItemMeta.__tostring = function(self)
    return string.format(
        "%dx %s%s",
        self.count,
        self.id,
        self.nbt
    )
end

ItemMeta.__eq = function(a, b)
    return a:strictMatches(b)
        and a.count == b.count
end

Item = table.freeze(ItemAPI)

local TagMethods = {}

local TagMeta = {
    __index = TagMethods,
}

local TagAPI = {}

local function normalizeEntry(value): string
    if type(value) == "string" then
        return value
    end

    if type(value) == "table" then
        if type(value.id) == "string" then
            if getmetatable(value) == TagMeta then
                return "#" .. value.id
            end

            return value.id
        end
    end

    error("Expected an item, tag or resource location", 3)
end

local function forEachEntry(value, callback)
    if type(value) == "table" and value.id == nil then
        for _, entry in ipairs(value) do
            forEachEntry(entry, callback)
        end
    else
        callback(normalizeEntry(value))
    end
end

local function createTag(kind: string, id: string)
    assert(
        type(id) == "string",
        "Expected a tag identifier"
    )

    if id:sub(1, 1) == "#" then
        id = id:sub(2)
    end

    return table.freeze(setmetatable({
        id = id,
        kind = kind,
    }, TagMeta))
end

function TagAPI.of(id: string)
    return createTag("item", id)
end

function TagAPI.item(id: string)
    return createTag("item", id)
end

function TagAPI.block(id: string)
    return createTag("block", id)
end

function TagAPI.fluid(id: string)
    return createTag("fluid", id)
end

function TagAPI.entityType(id: string)
    return createTag("entity_type", id)
end

function TagAPI.gameEvent(id: string)
    return createTag("game_event", id)
end

local function checkPhase()
    assert(
        phase == "tags",
        "Tag modifications must be performed in tag_scripts"
    )
end

function TagMethods:create()
    checkPhase()

    host(
        "tag.create",
        self.kind,
        self.id
    )

    return self
end

function TagMethods:add(value, required: boolean?)
    checkPhase()

    forEachEntry(value, function(entry)
        host(
            "tag.add",
            self.kind,
            self.id,
            entry,
            tostring(required ~= false)
        )
    end)

    return self
end

function TagMethods:addOptional(value)
    return self:add(value, false)
end

function TagMethods:remove(value)
    checkPhase()

    forEachEntry(value, function(entry)
        host(
            "tag.remove",
            self.kind,
            self.id,
            entry,
            "false"
        )
    end)

    return self
end

function TagMethods:clear()
    checkPhase()

    host(
        "tag.clear",
        self.kind,
        self.id
    )

    return self
end

function TagMethods:replace(values)
    return self:clear():add(values)
end

function TagMethods:asIngredient(): string
    return "#" .. self.id
end

TagMeta.__tostring = function(self)
    return "#" .. self.id
end

table.freeze(TagMethods)
table.freeze(TagMeta)

Tag = table.freeze(TagAPI)

view = table.freeze({
    hideItem = function(selector: string)
        host("view.hideItem", selector)
    end,

    hideItems = function(selector: string)
        host("view.hideItem", selector)
    end,

    hideRecipe = function(id: string)
        host("view.hideRecipe", id)
    end,

    addInformation = function(
        selector: string,
        description: string
    )
        host(
            "view.addInformation",
            selector,
            description
        )
    end,

    addAlias = function(
        selector: string,
        alias: string
    )
        host(
            "view.addAlias",
            selector,
            alias
        )
    end,

    removeAndHide = function(
        selector: string,
        nbt: (string | {[string]: any})?,
        inverted: boolean?
    )
        local snbt = ""

        if type(nbt) == "table" then
            snbt = NBT.Serialize(nbt)
        elseif type(nbt) == "string" then
            snbt = nbt
        elseif nbt ~= nil then
            error("Expected NBT table or SNBT string")
        end

        host(
            "view.removeAndHide",
            selector,
            snbt,
            tostring(inverted == true)
        )
    end,
    hideExcept = function(
        selector: string,
        nbt: string | {[string]: any}
    )
        local snbt = if type(nbt) == "table"
            then NBT.Serialize(nbt)
            else nbt

        host("view.removeAndHide", selector, snbt, "true")
    end,
})

local function createItemStack(data)
    local item = Item.of(
        data.itemId,
        tonumber(data.itemCount) or 0,
        data.itemNbt
    )

    item.name = data.itemName
    item.damage = tonumber(data.itemDamage) or 0
    item.maxDamage = tonumber(data.itemMaxDamage) or 0
    item.maxStackSize = tonumber(data.itemMaxStackSize) or 64

    return item
end


Debug = table.freeze({
    IsEnabled = function(): boolean
        return host("debug.enabled") == "true"
    end,

    Log = function(...)
        local args = table.pack(...)

        for i = 1, args.n do
            args[i] = tostring(args[i])
        end

        host("debug.log", table.concat(args, " ", 1, args.n))
    end,

    Assert = function(condition: any, message: string?)
        if not condition then
            error(message or "Assertion failed", 2)
        end
    end,

    Measure = function(name: string, callback: () -> ...any)
        local start = os.clock()
        local results = table.pack(pcall(callback))
        local elapsed = (os.clock() - start) * 1000

        Debug.Log(
            string.format("%s: %.3fms", name, elapsed)
        )

        if not results[1] then
            error(results[2], 2)
        end

        return table.unpack(results, 2, results.n)
    end,
})


local function dispatchItemEvent(name, data, event)
    local listeners = ItemCallbacks[name]

    if not listeners or #listeners == 0 then
        return
    end

    event.item = createItemStack(data)
    event.hand = data.hand
    event.cancelable = data.cancelable == "true"

    if data.blockId then
        event.block = table.freeze({
            id = data.blockId,
            x = tonumber(data.x),
            y = tonumber(data.y),
            z = tonumber(data.z),
            face = data.face,
            dimension = data.dimension,
        })
    end

    if data.entityUuid then
        event.target = table.freeze({
            uuid = data.entityUuid,
            type = data.entityType,
        })
    end

    table.freeze(event)

    for _, entry in listeners do
        local ok, err = pcall(function()
            if matchesSelector(entry.selector, event.item.id) then
                entry.callback(event)
            end
        end)

        if not ok then
            host("warn", name .. ": " .. tostring(err))
        end
    end
end


local function jsonString(s)
    return '"' .. s:gsub('[%z\1-\31\\"]', function(c)
        if c == '"' then return '\\"' end
        if c == '\\' then return '\\\\' end

        return string.format("\\u%04x", string.byte(c))
    end) .. '"'
end

local function jsonEncode(value, visited, depth)
    assert(depth <= 32, "definition is too deeply nested")

    local kind = type(value)

    if kind == "string" then
        return jsonString(value)
    elseif kind == "boolean" then
        return tostring(value)
    elseif kind == "number" then
        assert(
            value == value and math.abs(value :: number) < math.huge,
            "Nonfinite number"
        )

        return tostring(value)
    end

    assert(kind == "table", "Unsupported property type: " .. kind)
    assert(not visited[value], "Cyclic GTCEu definition")

    visited[value] = true

    local parts = {}
    local count, largest = 0, 0
    local array = true

    for key in value do
        count += 1

        if type(key) ~= "number" or key < 1 or key % 1 ~= 0 then
            array = false
        else
            largest = math.max(largest, key)
        end
    end

    if array and count > 0 then
        assert(count == largest, "Sparse GTCEu array")

        for i = 1, count do
            parts[i] = jsonEncode(value[i], visited, depth + 1)
        end
    else
        array = false

        local keys = {}

        for key in value do
            assert(type(key) == "string", "Expected string key")
            table.insert(keys, key)
        end

        table.sort(keys)

        for _, key in keys do
            table.insert(
                parts,
                jsonString(key) .. ":" ..
                    jsonEncode(value[key], visited, depth + 1)
            )
        end
    end

    visited[value] = nil

    return if array
        then "[" .. table.concat(parts, ",") .. "]"
        else "{" .. table.concat(parts, ",") .. "}"
end

local function recipeIngredient(value: any)
    if type(value) == "string" then
        if string.sub(value, 1, 1) == "#" then
            return {tag = string.sub(value, 2)}
        end
        return {item = value}
    end
    if type(value) == "table" and #value > 0 then
        local result = {}
        for i, entry in ipairs(value) do result[i] = recipeIngredient(entry) end
        return result
    end
    assert(type(value) == "table", "Expected recipe ingredient")
    return value
end

local function recipeResult(value)
    return if type(value) == "string" then {item = value} else value
end

local function addRecipe(id, definition)
    assert(phase == "server", "Recipes require server scripts")
    return host("recipes.add", id, jsonEncode(definition, {}, 0))
end

local function cooking(kind, defaultTime)
    return function(id, output, input, experience, time)
        return addRecipe(id, {type = "minecraft:" .. kind,
            ingredient = recipeIngredient(input), result = output,
            experience = experience or 0, cookingtime = time or defaultTime})
    end
end

Recipes = table.freeze({
    custom = addRecipe,
    remove = function(id)
        assert(phase == "server", "Recipes require server scripts")
        return host("recipes.remove", id)
    end,
    shaped = function(id, output, pattern, keys)
        local mapped = {}
        for key, value in keys do mapped[key] = recipeIngredient(value) end
        return addRecipe(id, {type = "minecraft:crafting_shaped", pattern = pattern,
            key = mapped, result = recipeResult(output)})
    end,
    shapeless = function(id, output, inputs)
        local mapped = {}
        for i, value in ipairs(inputs) do mapped[i] = recipeIngredient(value) end
        return addRecipe(id, {type = "minecraft:crafting_shapeless", ingredients = mapped,
            result = recipeResult(output)})
    end,
    smelting = cooking("smelting", 200),
    blasting = cooking("blasting", 100),
    smoking = cooking("smoking", 100),
    campfire = cooking("campfire_cooking", 600),
    stonecutting = function(id, output, input, count)
        return addRecipe(id, {type = "minecraft:stonecutting", ingredient = recipeIngredient(input),
            result = output, count = count or 1})
    end,
    smithing = function(id, output, template, base, addition)
        return addRecipe(id, {type = "minecraft:smithing_transform", result = recipeResult(output),
            template = recipeIngredient(template), base = recipeIngredient(base), addition = recipeIngredient(addition)})
    end,
})

local __mods = {}
__mods.loaded = function(id: string)
    return host("mods.loaded", id) == "true"
end

if host("mods.loaded", "gtceu") == "true" then


        local predicateMethods = {}
        local predicateMeta = {
            __index = predicateMethods,
        }

        local function predicate(kind, fields)
            fields = fields or {}
            fields.kind = kind

            return setmetatable(fields, predicateMeta)
        end

        local function copyPredicate(self)
            return setmetatable(table.clone(self), predicateMeta)
        end

        function predicateMethods:orPredicate(other)
            local result = copyPredicate(self)

            result.alternatives = table.clone(result.alternatives or {})

            table.insert(result.alternatives, other)

            return result
        end

        function predicateMethods:orAbility(...)
            return self:orPredicate(predicate("abilities", {
                ids = {...},
            }))
        end

        for _, name in {"min", "max", "exact", "preview"} do
            predicateMethods[name] = function(self, amount)
                local result = copyPredicate(self)

                result.limits = table.clone(result.limits or {})
                result.limits[name] = amount

                return result
            end
        end


        local predicates = table.freeze({
            blocks = function(...)
                return predicate("blocks", {
                    ids = {...},
                })
            end,

            tag = function(id)
                return predicate("tag", {
                    id = id,
                })
            end,

            machines = function(...)
                return predicate("machines", {
                    ids = {...},
                })
            end,

            abilities = function(...)
                return predicate("abilities", {
                    ids = {...},
                })
            end,

            autoAbilities = function()
                return predicate("autoAbilities")
            end,

            heatingCoils = function()
                return predicate("heatingCoils")
            end,

            air = function()
                return predicate("air")
            end,

            any = function()
                return predicate("any")
            end,
        })


        local function gtDefine(kind, id, options)
            if kind == "recipe" then
                assert(
                    phase == "startup" or phase == "server",
                    "GTCEu recipes require startup or server scripts"
                )
            else
                assert(
                    phase == "startup",
                    "GTCEu content definitions require startup scripts"
                )
            end

            assert(
                type(id) == "string" and type(options) == "table",
                "Expected ID and options"
            )

            return host(
                "gtceu." .. kind,
                id,
                jsonEncode(options, {}, 0)
            )
        end


        local function gtEvent(name)
            return function(id, callback)
                assert(
                    type(id) == "string" and type(callback) == "function",
                    "Expected machine ID and callback"
                )

                register("gtceu." .. name, function(event)
                    if event.machineId == id then
                        callback(event)
                    end
                end)
            end
        end

    __mods.GTCEu = table.freeze({
        available = function()
            return true
        end,

        Predicates = predicates,

        Materials = table.freeze({
            register = function(id, options)
                return gtDefine("material", id, options)
            end,
            modify = function(id, options)
                return gtDefine("modifyMaterial", id, options)
            end,
        }),
        Elements = table.freeze({
            register = function(id, options)
                return gtDefine("element", id, options)
            end,
        }),
        IconSets = table.freeze({
            register = function(id, options)
                return gtDefine("iconSet", id, options)
            end,
        }),

        recipeType = function(id, options)
            return gtDefine("recipeType", id, options)
        end,

        multiblock = function(id, options)
            return gtDefine("multiblock", id, options)
        end,

        recipe = function(id, options)
            return gtDefine("recipe", id, options)
        end,

        heatingCoil = function(id, options)
            return gtDefine("heatingCoil", id, options)
        end,

        events = table.freeze({
            formed = gtEvent("formed"),
            invalidated = gtEvent("invalidated"),
            recipeStarted = gtEvent("recipeStarted"),
            recipeFinished = gtEvent("recipeFinished"),
        })
    })
end

mods = table.freeze(__mods)

local function EncodeJSON(value: any): string
    local visited = {}

    local function Encode(current: any, depth: number): string
        assert(depth <= 32, "JSON nesting limit exceeded")

        local kind = type(current)

        if kind == "nil" then
            return "null"

        elseif kind == "string" then
            return escapeJson(current)

        elseif kind == "boolean" then
            return tostring(current)

        elseif kind == "number" then
            assert(
                current == current and math.abs(current) < math.huge,
                "Cannot encode non-finite number"
            )

            return tostring(current)

        elseif kind ~= "table" then
            error("Cannot encode JSON type: " .. kind)
        end

        assert(not visited[current], "Circular JSON reference")
        visited[current] = true

        local count = 0
        local largest = 0
        local isArray = true
        local parts = {}

        for key in current do
            count += 1

            if type(key) == "number"
                and key >= 1
                and key % 1 == 0 then

                largest = math.max(largest, key)
            else
                isArray = false
            end
        end

        local result

        if isArray and count > 0 then
            assert(largest == count, "Sparse JSON array")

            for index = 1, count do
                parts[index] = Encode(current[index], depth + 1)
            end

            result = "[" .. table.concat(parts, ",") .. "]"
        else
            for key, item in current do
                assert(type(key) == "string", "Invalid JSON object key")

                table.insert(
                    parts,
                    escapeJson(key) .. ":" .. Encode(item, depth + 1)
                )
            end

            result = "{" .. table.concat(parts, ",") .. "}"
        end

        visited[current] = nil

        return result
    end

    return Encode(value, 0)
end

local HazardsAPI = {}

local function RegisterHazard(kind, selector, properties)
    assert(
        phase == "startup" or phase == "server",
        "Hazards can only be registered by server-side scripts"
    )

    assert(type(selector) == "string", "Expected selector")
    assert(type(properties) == "table", "Expected properties")

    host(
        "hazard.register",
        kind,
        selector,
        EncodeJSON(properties)
    )
end

function HazardsAPI.item(selector, properties)
    RegisterHazard("item", selector, properties)
end

function HazardsAPI.fluid(selector, properties)
    RegisterHazard("fluid", selector, properties)
end

function HazardsAPI.removeItem(selector)
    return host(
        "hazard.remove",
        "item",
        selector
    ) == "true"
end

function HazardsAPI.removeFluid(selector)
    return host(
        "hazard.remove",
        "fluid",
        selector
    ) == "true"
end

function HazardsAPI.clear()
    host("hazard.clear")
end

Hazards = table.freeze(HazardsAPI)

if phase == "client" then
    local listeners = {}
    local function signal(event)
        return table.freeze({
            Connect = function(_, callback)
                assert(type(callback) == "function", "Expected callback")
                local list = listeners[event]
                if not list then
                    list = {}
                    listeners[event] = list
                end
                assert(#list < 256, "Too many listeners")
                local connection = {active = true, callback = callback}
                table.insert(list, connection)
                return table.freeze({
                    Disconnect = function()
                        connection.active = false
                    end,
                })
            end,
        })
    end
    ClientEvents = table.freeze({
        Tick = signal("client.tick"),
        ItemTooltip = signal("client.tooltip"),
        ScreenOpening = signal("client.screen"),
        KeyInput = signal("client.key"),
        RenderHUD = signal("client.hud"),
    })
    Client = table.freeze({
        GetScreen = function()
            local screen = host("client.screen.name")
            return if screen == "" then nil else screen
        end,
        IsKeyDown = function(key)
            return host("client.key.down", tostring(key)) == "true"
        end,
    })
    RecipeViewer = table.freeze({
        hideItem = function(selector) host("recipeviewer.hideItem", selector) end,
        hideItems = function(selector) host("recipeviewer.hideItem", selector) end,
        hideRecipe = function(id) host("recipeviewer.hideRecipe", id) end,
        addInformation = function(selector, text) host("recipeviewer.addInformation", selector, text) end,
        addAlias = function(selector, text) host("recipeviewer.addAlias", selector, text) end,
    })
    local function color(value)
        return string.format("%08x", value or 0xffffffff)
    end
    return function(event, fields)
        local list = listeners[event]
        if not list then return end
        local context = {
            Tick = tonumber(fields.tick),
            Item = fields.item,
            Count = tonumber(fields.count),
            Screen = fields.screen,
            Key = tonumber(fields.key),
            Action = tonumber(fields.action),
            Modifiers = tonumber(fields.modifiers),
            Width = tonumber(fields.width),
            Height = tonumber(fields.height),
        }
        if event == "client.tooltip" then
            context.AddLine = function(_, text)
                host("client.tooltip.add", fields.token, text)
            end
        elseif event == "client.hud" then
            context.DrawText = function(_, text, x, y, argb)
                host("client.render.text", fields.token, text, tostring(math.floor(x)), tostring(math.floor(y)), color(argb))
            end
            context.Fill = function(_, x1, y1, x2, y2, argb)
                host("client.render.fill", fields.token, tostring(math.floor(x1)), tostring(math.floor(y1)), tostring(math.floor(x2)), tostring(math.floor(y2)), color(argb))
            end
        end
        table.freeze(context)
        for i = 1, #list do
            if list[i].active then
                local ok, err = pcall(list[i].callback, context)
                if not ok then
                    list[i].active = false
                    warn(event, err)
                end
            end
        end
    end
end

return function(event, fields)
    local isItemEvent = event:sub(1, 5) == "item."

    local listeners = if isItemEvent
        then ItemCallbacks[event]
        else callbacks[event]

    if not listeners or #listeners == 0 then
        return
    end

    local context = {
        tick = tonumber(fields.tick),
    }

    if fields.playerUuid then
        context.player = createPlayer(fields)
    end

    if event == "block.broken" or fields.cancelable == "true" then
        context.cancel = function()
            host("event.cancel", fields.token)
        end
    end

    if isItemEvent then
        dispatchItemEvent(event, fields, context)
        return
    end

    if event == "block.broken" then
        context.block = table.freeze({
            id = fields.blockId,
            x = tonumber(fields.x),
            y = tonumber(fields.y),
            z = tonumber(fields.z),
            dimension = fields.dimension,
        })
    end

    table.freeze(context)

    for index = 1, #listeners do
        local ok, err = pcall(listeners[index], context)

        if not ok then
            host("warn", event .. ": " .. tostring(err))
        end
    end
end
