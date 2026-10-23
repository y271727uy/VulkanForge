# Resources

Use `ResourceId` to access resources already visible to Minecraft's resource
manager:

```java
ResourceId icon = new ResourceId("example_addon", "textures/gui/icon.png");
if (context.resources().exists(icon)) {
    try (InputStream stream = context.resources().open(icon).orElseThrow()) {
        // Read addon-owned data.
    }
}
```

`ResourceId` validates its namespace and rejects path traversal. Resource
access is read-only in API 1.0. The API does not replace Minecraft's resource
reload system or add a shader-registration system.
